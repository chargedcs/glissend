package dev.glissend.sms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.ui.graphics.Color
import dev.glissend.ui.Conversation
import dev.glissend.ui.TextMessage
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal sealed interface ChatWallpaper {
    data object Default : ChatWallpaper
    data class Preset(val id: String) : ChatWallpaper
    data class Photo(val key: String) : ChatWallpaper
}

internal data class WallpaperPreset(
    val id: String,
    val label: String,
    val lightColors: List<Color>,
    val darkColors: List<Color>,
)

internal val wallpaperPresets: List<WallpaperPreset> = listOf(
    WallpaperPreset(
        id = "dusk",
        label = "Dusk",
        lightColors = listOf(Color(0xFFF6D5C9), Color(0xFFD9C3E6), Color(0xFFC2D4EC)),
        darkColors = listOf(Color(0xFF3A1E2F), Color(0xFF281B3D), Color(0xFF142138)),
    ),
    WallpaperPreset(
        id = "tide",
        label = "Tide",
        lightColors = listOf(Color(0xFFC8E9E6), Color(0xFFB5D8EE), Color(0xFFD4EBF2)),
        darkColors = listOf(Color(0xFF0B2F35), Color(0xFF102A44), Color(0xFF091B2B)),
    ),
    WallpaperPreset(
        id = "amber",
        label = "Amber",
        lightColors = listOf(Color(0xFFFCE6C3), Color(0xFFF4CEB8), Color(0xFFEBD9C8)),
        darkColors = listOf(Color(0xFF3D2814), Color(0xFF351D1B), Color(0xFF1F1816)),
    ),
    WallpaperPreset(
        id = "iris",
        label = "Iris",
        lightColors = listOf(Color(0xFFDBD4F7), Color(0xFFC7DAF5), Color(0xFFECD5EC)),
        darkColors = listOf(Color(0xFF241E46), Color(0xFF1A2744), Color(0xFF2C1933)),
    ),
    WallpaperPreset(
        id = "meadow",
        label = "Meadow",
        lightColors = listOf(Color(0xFFD6ECD2), Color(0xFFBCE1D8), Color(0xFFE4F0D5)),
        darkColors = listOf(Color(0xFF163120), Color(0xFF112C2A), Color(0xFF1E2D1A)),
    ),
    WallpaperPreset(
        id = "slate",
        label = "Slate",
        lightColors = listOf(Color(0xFFD8DEE6), Color(0xFFC4CCD6), Color(0xFFE4E7EC)),
        darkColors = listOf(Color(0xFF1B2028), Color(0xFF12161D), Color(0xFF252B36)),
    ),
)

internal fun TextMessage.pinKey(): String = "${if (mms) "mms" else "sms"}:$id:$time"

internal class ChatPreferences(private val context: Context) {
    private val prefs = context.getSharedPreferences("chat_preferences", Context.MODE_PRIVATE)
    private val wallpaperDir = File(context.filesDir, "chat-wallpapers")
    private val wallpaperDecoding = Dispatchers.IO.limitedParallelism(2)

    fun key(conversation: Conversation): String? {
        val raw = conversation.address.ifEmpty { conversation.unavailableReplyAddress }
        if (raw.isBlank()) return null
        val members = raw.split(',').mapNotNull { dialablePhoneNumber(it.trim()) }.distinct().sorted()
        if (members.isEmpty()) return null
        val identity = "${conversation.id}:${members.joinToString(",")}"
        return MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    fun groupName(chatKey: String): String? =
        prefs.getString("group_name:$chatKey", null)?.takeIf(String::isNotBlank)

    fun setGroupName(chatKey: String, name: String?) {
        val clean = name?.trim()?.take(60).orEmpty()
        if (clean.isEmpty()) prefs.edit().remove("group_name:$chatKey").apply()
        else prefs.edit().putString("group_name:$chatKey", clean).apply()
    }

    fun pinnedKeys(chatKey: String): Set<String> =
        prefs.getStringSet("pins:$chatKey", null)?.toSet().orEmpty()

    fun togglePin(chatKey: String, messageKey: String): Set<String> {
        val updated = pinnedKeys(chatKey).toMutableSet()
        if (!updated.add(messageKey)) updated.remove(messageKey)
        if (updated.isEmpty()) prefs.edit().remove("pins:$chatKey").apply()
        else prefs.edit().putStringSet("pins:$chatKey", updated).apply()
        return updated.toSet()
    }

    fun wallpaper(chatKey: String): ChatWallpaper {
        val stored = prefs.getString("wallpaper:$chatKey", null) ?: return ChatWallpaper.Default
        return when {
            stored.startsWith("preset:") -> {
                val id = stored.removePrefix("preset:")
                if (wallpaperPresets.any { it.id == id }) ChatWallpaper.Preset(id) else ChatWallpaper.Default
            }
            stored == "photo" && wallpaperFile(chatKey).exists() -> ChatWallpaper.Photo(chatKey)
            else -> ChatWallpaper.Default
        }
    }

    fun setPreset(chatKey: String, presetId: String?) {
        if (presetId.isNullOrBlank()) clearWallpaper(chatKey)
        else {
            wallpaperFile(chatKey).delete()
            prefs.edit().putString("wallpaper:$chatKey", "preset:$presetId").apply()
        }
    }

    suspend fun savePhoto(chatKey: String, uri: Uri): Boolean = withContext(wallpaperDecoding) {
        val bitmap = try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val size = info.size
                val longest = maxOf(size.width, size.height)
                if (longest > 1440) {
                    val ratio = 1440f / longest
                    decoder.setTargetSize(
                        (size.width * ratio).roundToInt().coerceAtLeast(1),
                        (size.height * ratio).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } catch (_: IOException) {
            return@withContext false
        } catch (_: SecurityException) {
            return@withContext false
        } catch (_: IllegalArgumentException) {
            return@withContext false
        }
        wallpaperDir.mkdirs()
        val file = AtomicFile(wallpaperFile(chatKey))
        try {
            val stream = file.startWrite()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)) {
                    throw IOException("Could not encode wallpaper")
                }
                file.finishWrite(stream)
                prefs.edit().putString("wallpaper:$chatKey", "photo").commit()
            } catch (_: IOException) {
                file.failWrite(stream)
                false
            }
        } catch (_: IOException) {
            false
        }
    }

    suspend fun loadPhoto(chatKey: String): Bitmap? = withContext(wallpaperDecoding) {
        val file = wallpaperFile(chatKey)
        if (!file.exists()) return@withContext null
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val size = info.size
                val longest = maxOf(size.width, size.height)
                if (longest > 1440) {
                    val ratio = 1440f / longest
                    decoder.setTargetSize(
                        (size.width * ratio).roundToInt().coerceAtLeast(1),
                        (size.height * ratio).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun clearWallpaper(chatKey: String) {
        wallpaperFile(chatKey).delete()
        prefs.edit().remove("wallpaper:$chatKey").apply()
    }

    fun clearConversation(chatKey: String) {
        wallpaperFile(chatKey).delete()
        prefs.edit()
            .remove("group_name:$chatKey")
            .remove("pins:$chatKey")
            .remove("wallpaper:$chatKey")
            .apply()
    }

    private fun wallpaperFile(key: String): File {
        require(key.length == 64 && key.all { it in '0'..'9' || it in 'a'..'f' })
        return File(wallpaperDir, "$key.jpg")
    }
}

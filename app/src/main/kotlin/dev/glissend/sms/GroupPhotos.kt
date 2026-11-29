package dev.glissend.sms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import dev.glissend.ui.Conversation
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal val avatarDecoding = Dispatchers.IO.limitedParallelism(2)

internal fun readAvatar(source: ImageDecoder.Source): Bitmap? = try {
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val ratio = (160f / maxOf(size.width, size.height)).coerceAtMost(1f)
        decoder.setTargetSize(
            (size.width * ratio).roundToInt().coerceAtLeast(1),
            (size.height * ratio).roundToInt().coerceAtLeast(1),
        )
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

internal class GroupPhotos(private val context: Context) {
    private val directory = File(context.filesDir, "group-photos")

    fun key(conversation: Conversation): String? {
        val members = conversation.address.split(',').map {
            dialablePhoneNumber(it.trim()) ?: return null
        }.distinct().sorted()
        if (members.size < 2) return null
        // Bind to the recipients as well as the Android thread in case Android reuses an ID.
        val identity = "${conversation.id}:${members.joinToString(",")}"
        return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    suspend fun load(key: String): Bitmap? = withContext(avatarDecoding) {
        val file = file(key)
        if (!file.exists()) null else readAvatar(ImageDecoder.createSource(file))
    }

    suspend fun save(key: String, uri: Uri): Boolean = withContext(avatarDecoding) {
        val bitmap = readAvatar(ImageDecoder.createSource(context.contentResolver, uri)) ?: return@withContext false
        val file = AtomicFile(file(key))
        try {
            val stream = file.startWrite()
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException("Could not encode avatar")
                file.finishWrite(stream)
                true
            } catch (_: IOException) {
                file.failWrite(stream)
                false
            }
        } catch (_: IOException) {
            false
        }
    }

    suspend fun remove(key: String): Boolean = withContext(avatarDecoding) {
        val file = file(key)
        AtomicFile(file).delete()
        !file.exists()
    }

    private fun file(key: String): File {
        require(key.length == 64 && key.all { it in '0'..'9' || it in 'a'..'f' })
        return File(directory, "$key.png")
    }
}

package dev.glissend.ui

import android.content.ContentUris
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.Telephony.Mms
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val mediaParts = Uri.withAppendedPath(Mms.CONTENT_URI, "part")
private val imageDecoding = Dispatchers.IO.limitedParallelism(2)

@Composable
internal fun MmsImages(parts: List<Long>) {
    val colours = MaterialTheme.colorScheme
    var visible by remember { mutableStateOf<Long?>(null) }
    LazyRow(
        modifier = Modifier.widthIn(max = 305.dp).padding(top = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(parts, key = { it }) { part ->
            Box(
                Modifier.size(width = 124.dp, height = 106.dp)
                    .clip(RoundedCornerShape(16.dp)).background(colours.surface)
                    .clickable { visible = part }
                    .semantics { contentDescription = "Open image attachment" },
                contentAlignment = Alignment.Center,
            ) {
                AttachmentImage(ContentUris.withAppendedId(mediaParts, part), 384, null, ContentScale.Crop)
            }
        }
    }

    visible?.let { part ->
        Dialog(onDismissRequest = { visible = null }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(colours.surface).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 440.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    AttachmentImage(ContentUris.withAppendedId(mediaParts, part), 1600, "MMS image attachment", ContentScale.Fit)
                }
                TextButton(onClick = { visible = null }) { Text("Close image") }
            }
        }
    }
}

@Composable
internal fun DraftMmsImage(uri: Uri) {
    AttachmentImage(uri, 144, "Selected photo", ContentScale.Crop)
}

private data class Preview(val bitmap: ImageBitmap? = null, val failed: Boolean = false)

@Composable
private fun AttachmentImage(uri: Uri, maxSide: Int, label: String?, scale: ContentScale) {
    val provider = LocalContext.current.contentResolver
    val preview by produceState(Preview(), uri, maxSide, provider) {
        value = Preview()
        value = withContext(imageDecoding) {
            try {
                val source = ImageDecoder.createSource(provider, uri)
                val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val size = info.size
                    val longest = maxOf(size.width, size.height)
                    if (longest > maxSide) {
                        val ratio = maxSide.toFloat() / longest
                        decoder.setTargetSize(
                            (size.width * ratio).roundToInt().coerceAtLeast(1),
                            (size.height * ratio).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
                Preview(image.asImageBitmap())
            } catch (_: IOException) {
                Preview(failed = true)
            } catch (_: SecurityException) {
                Preview(failed = true)
            } catch (_: IllegalArgumentException) {
                Preview(failed = true)
            }
        }
    }
    val bitmap = preview.bitmap
    when {
        bitmap != null -> Image(
            bitmap, label,
            if (scale == ContentScale.Crop) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            contentScale = scale,
        )
        preview.failed -> Text("Image unavailable", style = MaterialTheme.typography.labelMedium)
        else -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
    }
}

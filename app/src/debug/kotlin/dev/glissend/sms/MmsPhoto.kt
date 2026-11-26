package dev.glissend.sms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

internal fun encodeMmsPhoto(context: Context, uri: Uri, budget: Int): ByteArray {
    require(uri.scheme == "content") { "Choose an image from the system picker." }
    require(budget > 0) { "This carrier's MMS limit is too small for a photo." }

    val bitmap = try {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val size = info.size
            require(size.width.toLong() * size.height <= 100_000_000L) { "Choose a smaller image." }
            val scale = minOf(1f, 1280f / maxOf(size.width, size.height))
            decoder.setTargetSize(
                (size.width * scale).roundToInt().coerceAtLeast(1),
                (size.height * scale).roundToInt().coerceAtLeast(1),
            )
        }
    } catch (_: IOException) {
        throw IllegalArgumentException("Could not read the photo. Choose it again.")
    } catch (_: SecurityException) {
        throw IllegalArgumentException("Glissend lost access to this photo. Choose it again.")
    }
    try {
        val output = ByteArrayOutputStream()
        for (quality in listOf(87, 70, 50, 32)) {
            output.reset()
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output) && output.size() <= budget) {
                return output.toByteArray()
            }
        }
        throw IllegalArgumentException("The photo exceeds your carrier's MMS limit.")
    } finally {
        bitmap.recycle()
    }
}

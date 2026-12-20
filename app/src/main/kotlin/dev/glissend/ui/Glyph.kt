package dev.glissend.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class Symbol {
    Mark, Search, Compose, Back, Close, Send, Contact, Photo, Delete, More, Settings,
    Call, Pin, Link, Wallpaper, Copy, Edit, Plus, Check, Gallery,
}

@Composable
internal fun Glyph(
    symbol: Symbol,
    label: String?,
    colour: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 22.dp,
) {
    val semantics = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(Modifier.size(size).then(semantics)) {
        val u = this.size.width / 24f
        fun pos(x: Float, y: Float) = Offset(x * u, y * u)
        val stroke = 1.8f * u
        fun line(x: Float, y: Float, xx: Float, yy: Float) =
            drawLine(colour, pos(x, y), pos(xx, yy), stroke, StrokeCap.Round)
        when (symbol) {
            Symbol.Mark -> {
                drawOval(colour, pos(2.8f, 4f), Size(18.4f * u, 14f * u), style = Stroke(stroke))
                line(6f, 16f, 4.5f, 20.5f)
                line(4.5f, 20.5f, 10f, 18f)
                line(9f, 12f, 15f, 10f)
            }
            Symbol.Search -> {
                drawCircle(colour, 5.5f * u, pos(10.5f, 10.5f), style = Stroke(stroke))
                line(15f, 15f, 20f, 20f)
            }
            Symbol.Compose -> {
                drawRoundRect(colour, pos(4f, 6f), Size(14f * u, 14f * u), androidx.compose.ui.geometry.CornerRadius(3 * u), style = Stroke(stroke))
                rotate(-39f, pos(15f, 8f)) { line(11.5f, 8f, 21f, 8f) }
            }
            Symbol.Back -> {
                line(18f, 12f, 6f, 12f)
                line(6f, 12f, 11f, 7f)
                line(6f, 12f, 11f, 17f)
            }
            Symbol.Close -> {
                line(7f, 7f, 17f, 17f)
                line(17f, 7f, 7f, 17f)
            }
            Symbol.Delete -> {
                line(5f, 7f, 19f, 7f)
                line(9f, 7f, 10f, 4f)
                line(10f, 4f, 14f, 4f)
                line(14f, 4f, 15f, 7f)
                line(6.5f, 7f, 8f, 20f)
                line(8f, 20f, 16f, 20f)
                line(16f, 20f, 17.5f, 7f)
                line(12f, 11f, 12f, 16f)
            }
            Symbol.More -> {
                drawCircle(colour, 1.5f * u, pos(5f, 12f))
                drawCircle(colour, 1.5f * u, pos(12f, 12f))
                drawCircle(colour, 1.5f * u, pos(19f, 12f))
            }
            Symbol.Photo -> {
                drawRoundRect(colour, pos(3.5f, 5.5f), Size(17f * u, 13f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * u), style = Stroke(stroke))
                drawCircle(colour, 1.5f * u, pos(8.5f, 10f))
                line(6f, 16f, 11f, 12f)
                line(11f, 12f, 14f, 15f)
                line(14f, 15f, 17f, 12f)
            }
            Symbol.Contact -> {
                drawCircle(colour, 3.2f * u, pos(12f, 7.5f), style = Stroke(stroke))
                drawArc(colour, 190f, 160f, false, pos(4f, 13f), Size(16f * u, 12f * u), style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Symbol.Settings -> {
                drawCircle(colour, 6.9f * u, pos(12f, 12f), style = Stroke(stroke))
                drawCircle(colour, 2.4f * u, pos(12f, 12f), style = Stroke(stroke))
                for (angle in 0 until 360 step 45) {
                    rotate(angle.toFloat(), pos(12f, 12f)) { line(12f, 2.8f, 12f, 4.7f) }
                }
            }
            Symbol.Send -> {
                line(12f, 18f, 12f, 6f)
                line(12f, 6f, 7f, 11f)
                line(12f, 6f, 17f, 11f)
            }
            Symbol.Call -> {
                val path = Path().apply {
                    moveTo(6.6f * u, 4.4f * u)
                    lineTo(9.1f * u, 4.4f * u)
                    lineTo(10.3f * u, 8.2f * u)
                    lineTo(8.3f * u, 9.8f * u)
                    cubicTo(9.4f * u, 12.2f * u, 11.8f * u, 14.6f * u, 14.2f * u, 15.7f * u)
                    lineTo(15.8f * u, 13.7f * u)
                    lineTo(19.6f * u, 14.9f * u)
                    lineTo(19.6f * u, 17.4f * u)
                    cubicTo(19.6f * u, 19.0f * u, 18.2f * u, 20.1f * u, 16.5f * u, 19.9f * u)
                    cubicTo(10.1f * u, 19.0f * u, 5.0f * u, 13.9f * u, 4.1f * u, 7.5f * u)
                    cubicTo(3.9f * u, 5.8f * u, 5.0f * u, 4.4f * u, 6.6f * u, 4.4f * u)
                    close()
                }
                drawPath(path, colour, style = Stroke(stroke, join = StrokeJoin.Round))
            }
            Symbol.Pin -> {
                rotate(40f, pos(12f, 12f)) {
                    line(8.2f, 5.2f, 15.8f, 5.2f)
                    line(9.6f, 5.2f, 8.8f, 12.2f)
                    line(14.4f, 5.2f, 15.2f, 12.2f)
                    line(6.8f, 12.2f, 17.2f, 12.2f)
                    line(12f, 12.2f, 12f, 20.2f)
                }
            }
            Symbol.Link -> {
                rotate(-45f, pos(12f, 12f)) {
                    drawRoundRect(colour, pos(3.2f, 9.0f), Size(8.4f * u, 6.0f * u), CornerRadius(3f * u), style = Stroke(stroke))
                    drawRoundRect(colour, pos(12.4f, 9.0f), Size(8.4f * u, 6.0f * u), CornerRadius(3f * u), style = Stroke(stroke))
                    line(8.6f, 12f, 15.4f, 12f)
                }
            }
            Symbol.Wallpaper -> {
                drawRoundRect(colour, pos(3.5f, 4.5f), Size(17f * u, 15f * u), CornerRadius(3.5f * u), style = Stroke(stroke))
                drawCircle(colour, 1.6f * u, pos(8.6f, 9.4f))
                line(5.2f, 16.4f, 9.8f, 12.2f)
                line(9.8f, 12.2f, 13.0f, 15.0f)
                line(13.0f, 15.0f, 16.2f, 11.4f)
                line(16.2f, 11.4f, 18.8f, 15.2f)
            }
            Symbol.Copy -> {
                drawRoundRect(colour, pos(8.5f, 8.5f), Size(11f * u, 11.5f * u), CornerRadius(2.5f * u), style = Stroke(stroke))
                val back = Path().apply {
                    moveTo(15.2f * u, 8.5f * u)
                    lineTo(15.2f * u, 6.0f * u)
                    cubicTo(15.2f * u, 4.9f * u, 14.3f * u, 4.0f * u, 13.2f * u, 4.0f * u)
                    lineTo(6.5f * u, 4.0f * u)
                    cubicTo(5.4f * u, 4.0f * u, 4.5f * u, 4.9f * u, 4.5f * u, 6.0f * u)
                    lineTo(4.5f * u, 13.5f * u)
                    cubicTo(4.5f * u, 14.6f * u, 5.4f * u, 15.5f * u, 6.5f * u, 15.5f * u)
                    lineTo(8.5f * u, 15.5f * u)
                }
                drawPath(back, colour, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Symbol.Edit -> {
                val pencil = Path().apply {
                    moveTo(5.0f * u, 15.8f * u)
                    lineTo(15.4f * u, 5.4f * u)
                    lineTo(18.6f * u, 8.6f * u)
                    lineTo(8.2f * u, 19.0f * u)
                    lineTo(4.2f * u, 19.8f * u)
                    close()
                }
                drawPath(pencil, colour, style = Stroke(stroke, join = StrokeJoin.Round))
                line(13.6f, 7.2f, 16.8f, 10.4f)
            }
            Symbol.Plus -> {
                line(12f, 5.5f, 12f, 18.5f)
                line(5.5f, 12f, 18.5f, 12f)
            }
            Symbol.Check -> {
                line(5.5f, 12.5f, 10.0f, 17.0f)
                line(10.0f, 17.0f, 18.8f, 7.4f)
            }
            Symbol.Gallery -> {
                drawRoundRect(colour, pos(4f, 4f), Size(6.8f * u, 6.8f * u), CornerRadius(1.8f * u), style = Stroke(stroke))
                drawRoundRect(colour, pos(13.2f, 4f), Size(6.8f * u, 6.8f * u), CornerRadius(1.8f * u), style = Stroke(stroke))
                drawRoundRect(colour, pos(4f, 13.2f), Size(6.8f * u, 6.8f * u), CornerRadius(1.8f * u), style = Stroke(stroke))
                drawRoundRect(colour, pos(13.2f, 13.2f), Size(6.8f * u, 6.8f * u), CornerRadius(1.8f * u), style = Stroke(stroke))
            }
        }
    }
}

package dev.glissend.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class Symbol { Mark, Search, Compose, Back, Close, Send, Contact, Photo, Delete, More, Settings }

@Composable
internal fun Glyph(symbol: Symbol, label: String?, colour: Color = MaterialTheme.colorScheme.onSurface) {
    val semantics = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(Modifier.size(22.dp).then(semantics)) {
        val u = size.width / 24f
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
        }
    }
}

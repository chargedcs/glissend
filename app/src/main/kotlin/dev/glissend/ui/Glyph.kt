package dev.glissend.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal typealias Symbol = dev.gliss.ui.Symbol

@Composable
internal fun Glyph(
    symbol: Symbol,
    label: String?,
    colour: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 22.dp,
) {
    dev.gliss.ui.Glyph(
        symbol = symbol,
        label = label,
        colour = colour,
        size = size,
    )
}

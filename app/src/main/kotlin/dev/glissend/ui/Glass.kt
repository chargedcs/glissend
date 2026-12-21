package dev.glissend.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeInput

internal val GlassPill: RoundedCornerShape get() = dev.gliss.ui.GlassPill
internal val GlassPanelShape: RoundedCornerShape get() = dev.gliss.ui.GlassPanelShape

@Composable
internal fun glassPanelColour(): Color = dev.gliss.ui.glassPanelColour()

@Composable
internal fun GlassMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    dev.gliss.ui.GlassMenu(expanded = expanded, dismiss = dismiss, content = content)
}

@Composable
internal fun GlassSurface(
    input: HazeInput,
    modifier: Modifier = Modifier,
    tint: Color = Color.Transparent,
    shape: RoundedCornerShape = GlassPill,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    dev.gliss.ui.GlassSurface(
        input = input,
        modifier = modifier,
        tint = tint,
        shape = shape,
        onClick = onClick,
        content = content,
    )
}

@Composable
internal fun GlassClearSurface(
    input: HazeInput,
    modifier: Modifier = Modifier,
    tint: Color = Color.Black.copy(alpha = 0.28f),
    shape: RoundedCornerShape = GlassPill,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    dev.gliss.ui.GlassClearSurface(
        input = input,
        modifier = modifier,
        tint = tint,
        shape = shape,
        onClick = onClick,
        content = content,
    )
}

@Composable
internal fun GlassSegmentedTabs(
    input: HazeInput,
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    dev.gliss.ui.GlassSegmentedTabs(
        input = input,
        labels = labels,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
    )
}

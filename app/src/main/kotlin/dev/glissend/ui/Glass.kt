package dev.glissend.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassTransformTarget
import dev.chrisbanes.haze.glass.hazeGlass

internal val GlassPill = RoundedCornerShape(percent = 50)

@Composable
internal fun GlassSurface(
    input: HazeInput,
    modifier: Modifier = Modifier,
    tint: Color = Color.Transparent,
    shape: RoundedCornerShape = GlassPill,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val style = remember(shape, tint) {
        GlassStyle.regular.then {
            shape(shape)
            optics { copy(refractionDisplacement = 21.dp) }
            if (tint != Color.Transparent) tint(tint)
            focused { lightingIntensity(0.55f) }
            pressed {
                animate(
                    toSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium),
                    fromSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow),
                ) {
                    scale(0.97f)
                    lightingIntensity(0.92f)
                    refractionMultiplier(1.13f)
                    whitePointDelta(0.06f)
                }
            }
        }
    }
    val action = if (onClick == null) Modifier else Modifier
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    Box(
        modifier = modifier.then(action)
            .shadow(6.dp, shape, clip = false)
            .hazeGlass(
                input = input,
                style = style,
                interactionSource = interaction,
                interactionTransformTarget = GlassTransformTarget.MaterialAndContent,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

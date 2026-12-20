package dev.glissend.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.glass.ChromaticAberrationMode
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassTransformTarget
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.SurfaceProfile
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal val GlassPill = RoundedCornerShape(percent = 50)
internal val GlassPanelShape = RoundedCornerShape(24.dp)

@Composable
internal fun glassPanelColour(): Color {
    val colours = MaterialTheme.colorScheme
    return lerp(colours.surface, colours.primary, 0.09f)
}

@Composable
internal fun GlassMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colours = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = dismiss,
        modifier = Modifier.background(Brush.linearGradient(listOf(
            lerp(colours.surface, colours.primary, 0.14f),
            colours.surface,
            lerp(colours.surface, colours.primary, 0.06f),
        )), GlassPanelShape),
        shape = GlassPanelShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        border = BorderStroke(1.dp, Brush.linearGradient(listOf(
            colours.primary.copy(alpha = 0.44f), colours.outlineVariant.copy(alpha = 0.64f),
        ))),
        content = content,
    )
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

@Composable
internal fun GlassClearSurface(
    input: HazeInput,
    modifier: Modifier = Modifier,
    tint: Color = Color.Black.copy(alpha = 0.28f),
    shape: RoundedCornerShape = GlassPill,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val style = remember(shape, tint) {
        GlassStyle.clear.then {
            shape(shape)
            surfaceProfile(SurfaceProfile.Squircle)
            optics { copy(refractionDisplacement = 20.dp, refractionProfile = RefractionProfile.Edge(16.dp)) }
            tint(tint)
            chromaticAberrationStrength(0.08f)
            specularIntensity(0.62f)
            edgeShadow(Color.Black.copy(alpha = 0.30f))
            hovered { lightingIntensity(0.55f) }
            pressed {
                animate(
                    toSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMedium),
                    fromSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                ) {
                    scale(0.95f)
                    lightingIntensity(0.96f)
                    refractionMultiplier(1.18f)
                    whitePointDelta(0.08f)
                }
            }
        }
    }
    val action = if (onClick == null) Modifier else Modifier
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    Box(
        modifier = modifier.then(action)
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

@Composable
internal fun GlassSegmentedTabs(
    input: HazeInput,
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val tabsContentHaze = rememberHazeState()
    val tabsContentInput = remember(tabsContentHaze) {
        HazeInput.Sources(state = tabsContentHaze, retention = HazeSourceRetention.ClearWhenUnavailable)
    }

    val count = labels.size.coerceAtLeast(1)
    var trackWidthPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var hovering by remember { mutableStateOf(false) }
    var lastHapticSlot by remember { mutableIntStateOf(selectedIndex) }
    var pointerBiasX by remember { mutableFloatStateOf(0f) }
    val slotPosition = remember { Animatable(selectedIndex.toFloat()) }
    val velocityStretch = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex, dragging) {
        if (!dragging) {
            val delta = abs(selectedIndex - slotPosition.value)
            if (delta > 0.01f) {
                launch {
                    velocityStretch.animateTo(
                        targetValue = (delta * 0.14f).coerceAtMost(0.18f),
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
                    )
                    velocityStretch.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 340f),
                    )
                }
                slotPosition.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 380f),
                )
            }
        }
    }

    val liftProgress by animateFloatAsState(
        targetValue = if (dragging) 1f else if (hovering) 0.55f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "Segmented lens lift",
    )

    val outerStyle = remember(colours.surface) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = 0.62f))
            optics {
                copy(
                    blurRadius = OpticalSizeValue.Fixed(16.dp),
                    refractionDisplacement = 18.dp,
                    refractionProfile = RefractionProfile.Edge(14.dp),
                )
            }
            edgeShadow(Color.Black.copy(alpha = 0.24f))
        }
    }
    val lensStyle = remember(colours.primary, colours.surface) {
        GlassStyle.clear.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            val lift = liftProgress.coerceIn(0f, 1f)
            val motion = (abs(velocityStretch.value) * 4f).coerceIn(0f, 1f)
            val active = maxOf(lift, motion)
            optics {
                copy(
                    refractionDisplacement = (10f + 12f * active).dp,
                    refractionProfile = RefractionProfile.Edge((10f + 6f * active).dp),
                    refractionStrength = 0.55f + 0.35f * active,
                )
            }
            tint(lerp(colours.primary.copy(alpha = 0.24f), colours.surface.copy(alpha = 0.14f), active))
            specularIntensity(0.45f + 0.42f * active)
            ambientResponse(0.20f + 0.32f * active)
            chromaticAberrationMode(ChromaticAberrationMode.Simple)
            chromaticAberrationStrength(0.04f + 0.18f * active)
            edgeShadow(Color.Black.copy(alpha = 0.16f + 0.12f * active))
            lightPosition(BiasAlignment(pointerBiasX.coerceIn(-1f, 1f), -0.35f))
        }
    }

    Box(
        modifier = modifier.fillMaxWidth().height(50.dp)
            .hazeGlass(input = input, style = outerStyle)
            .padding(4.dp)
            .onSizeChanged { trackWidthPx = it.width }
            .pointerInput(count) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter, PointerEventType.Move -> {
                                val x = event.changes.firstOrNull()?.position?.x ?: continue
                                if (trackWidthPx > 0) {
                                    pointerBiasX = ((x / trackWidthPx) * 2f - 1f).coerceIn(-1f, 1f)
                                }
                                if (event.type == PointerEventType.Enter) hovering = true
                            }
                            PointerEventType.Exit -> hovering = false
                        }
                    }
                }
            }
            .pointerInput(count, selectedIndex) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = trackWidthPx.toFloat().coerceAtLeast(1f)
                    val slotWidth = width / count
                    dragging = true
                    var lastX = down.position.x
                    val initialSlot = (down.position.x / slotWidth - 0.5f).coerceIn(0f, (count - 1).toFloat())
                    lastHapticSlot = initialSlot.roundToInt()
                    pointerBiasX = ((down.position.x / width) * 2f - 1f).coerceIn(-1f, 1f)
                    scope.launch {
                        slotPosition.animateTo(initialSlot, spring(dampingRatio = 0.8f, stiffness = 560f))
                    }
                    var currentSlot = initialSlot
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val x = change.position.x
                        val dx = x - lastX
                        lastX = x
                        change.consume()
                        pointerBiasX = ((x / width) * 2f - 1f).coerceIn(-1f, 1f)
                        currentSlot = (x / slotWidth - 0.5f).coerceIn(0f, (count - 1).toFloat())
                        val nearest = currentSlot.roundToInt().coerceIn(0, count - 1)
                        if (nearest != lastHapticSlot) {
                            lastHapticSlot = nearest
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        val stretch = (abs(dx) / slotWidth * 0.45f).coerceIn(0f, 0.16f)
                        scope.launch {
                            slotPosition.snapTo(currentSlot)
                            velocityStretch.snapTo(stretch)
                        }
                    }
                    val chosen = currentSlot.roundToInt().coerceIn(0, count - 1)
                    dragging = false
                    scope.launch {
                        velocityStretch.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 340f))
                        slotPosition.animateTo(chosen.toFloat(), spring(dampingRatio = 0.74f, stiffness = 400f))
                    }
                    onSelect(chosen)
                }
            },
    ) {
        val slotWidthDp = with(density) { (trackWidthPx.toFloat() / count).toDp() }
        // Base resting highlight pill beneath labels for crisp legibility
        if (trackWidthPx > 0) {
            val slotW = trackWidthPx.toFloat() / count
            Box(
                Modifier.fillMaxHeight()
                    .offset { IntOffset((slotPosition.value * slotW).roundToInt(), 0) }
                    .width(slotWidthDp)
                    .graphicsLayer {
                        val s = velocityStretch.value
                        scaleX = 1f + s
                        scaleY = 1f - s * 0.25f + liftProgress * 0.04f
                        transformOrigin = TransformOrigin.Center
                    }
                    .clip(GlassPill)
                    .background(colours.primary.copy(alpha = 0.18f)),
            )
        }
        // Labels layer sampled by the moving clear-glass lens
        Row(
            Modifier.fillMaxSize().hazeSource(tabsContentHaze),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clip(GlassPill)
                        .semantics { selected = isSelected }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (isSelected) colours.onBackground else colours.onSurfaceVariant,
                        style = type.labelMedium.copy(fontSize = 11.5.sp, letterSpacing = (-0.2).sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
        // Refractive clear-glass droplet riding over labels during press/drag/hover/transition
        if (trackWidthPx > 0) {
            val slotW = trackWidthPx.toFloat() / count
            val showRefraction = liftProgress > 0.02f || abs(velocityStretch.value) > 0.01f
            if (showRefraction) {
                Box(
                    Modifier.fillMaxHeight()
                        .offset { IntOffset((slotPosition.value * slotW).roundToInt(), 0) }
                        .width(slotWidthDp)
                        .graphicsLayer {
                            val s = velocityStretch.value
                            scaleX = 1f + s + liftProgress * 0.03f
                            scaleY = 1f - s * 0.22f + liftProgress * 0.06f
                            transformOrigin = TransformOrigin.Center
                        }
                        .hazeGlass(input = tabsContentInput, style = lensStyle),
                )
            }
        }
    }
}

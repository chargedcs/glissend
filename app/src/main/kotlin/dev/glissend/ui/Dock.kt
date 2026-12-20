package dev.glissend.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.glass.ChromaticAberrationMode
import dev.chrisbanes.haze.glass.GlassMemberTransition
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.GlassTransformPivot
import dev.chrisbanes.haze.glass.GlassTransformTarget
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.SurfaceProfile
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.hazeGlassContainer
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal enum class DockTab(val label: String, val accessibleLabel: String, val symbol: Symbol) {
    Conversations("Chats", "Conversations", Symbol.Mark),
    Contacts("Contacts", "Contacts", Symbol.Contact),
    Settings("Settings", "Settings", Symbol.Settings),
}

@Composable
internal fun LiquidDock(
    input: HazeInput,
    activeTab: DockTab,
    searching: Boolean,
    queryState: TextFieldState,
    compact: Boolean,
    active: Boolean,
    onSelectTab: (DockTab) -> Unit,
    onStartSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }

    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching, active) {
        if (searching && active) {
            runCatching { searchFocus.requestFocus() }
        }
    }

    val morphSpec = remember {
        spring<Float>(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
    }

    val isFrosted = LocalGlassAppearance.current == GlassAppearance.Frosted
    val isDark = colours.background.luminance() < 0.5f
    val dockBackdropTint by animateColorAsState(
        targetValue = when {
            isFrosted -> {
                if (isDark) lerp(colours.surface, colours.onSurface, 0.14f).copy(alpha = 0.88f)
                else lerp(colours.surface, colours.primary, 0.06f).copy(alpha = 0.88f)
            }
            else -> Color.Transparent
        },
        animationSpec = tween(260),
        label = "Dock backing",
    )
    val dockTint = when {
        isFrosted -> colours.surface.copy(alpha = if (compact) 0.72f else 0.60f)
        else -> colours.surface.copy(alpha = if (compact) 0.50f else 0.34f)
    }
    val dockBorder = remember(isFrosted, isDark, colours.outlineVariant) {
        if (isFrosted) {
            val edge = if (isDark) Color.White.copy(alpha = 0.14f) else colours.outlineVariant.copy(alpha = 0.46f)
            Brush.linearGradient(listOf(edge, edge))
        } else null
    }
    val outerCapsuleStyle = remember(dockTint, isFrosted) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(dockTint)
            if (isFrosted) {
                optics {
                    copy(
                        blurRadius = OpticalSizeValue.Fixed(32.dp),
                        refractionDisplacement = 8.dp,
                        refractionProfile = RefractionProfile.Edge(8.dp),
                        refractionStrength = 0.28f,
                    )
                }
                specularIntensity(0.20f)
                ambientResponse(0.10f)
                chromaticAberrationStrength(0f)
                edgeShadow(Color.Black.copy(alpha = 0.18f))
            } else {
                optics {
                    copy(
                        refractionDisplacement = 26.dp,
                        refractionProfile = RefractionProfile.Edge(20.dp),
                        refractionStrength = 0.84f,
                    )
                }
                chromaticAberrationMode(ChromaticAberrationMode.Simple)
                chromaticAberrationStrength(0.10f)
                specularIntensity(0.64f)
                ambientResponse(0.26f)
                edgeShadow(Color.Black.copy(alpha = 0.24f))
            }
            hovered { lightingIntensity(0.55f) }
            focused { lightingIntensity(0.55f) }
            pressed {
                animate(
                    toSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium),
                    fromSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow),
                ) {
                    lightingIntensity(0.88f)
                    refractionMultiplier(if (isFrosted) 1.04f else 1.14f)
                    whitePointDelta(0.05f)
                }
            }
        }
    }
    val searchOrbStyle = remember(dockTint, isFrosted) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(dockTint)
            if (isFrosted) {
                optics {
                    copy(
                        blurRadius = OpticalSizeValue.Fixed(32.dp),
                        refractionDisplacement = 8.dp,
                        refractionProfile = RefractionProfile.Edge(8.dp),
                        refractionStrength = 0.28f,
                    )
                }
                specularIntensity(0.22f)
                ambientResponse(0.10f)
                chromaticAberrationStrength(0f)
                edgeShadow(Color.Black.copy(alpha = 0.18f))
            } else {
                optics {
                    copy(
                        refractionDisplacement = 28.dp,
                        refractionProfile = RefractionProfile.Edge(20.dp),
                        refractionStrength = 0.86f,
                    )
                }
                chromaticAberrationMode(ChromaticAberrationMode.Simple)
                chromaticAberrationStrength(0.10f)
                specularIntensity(0.66f)
                ambientResponse(0.28f)
                edgeShadow(Color.Black.copy(alpha = 0.24f))
            }
            hovered { lightingIntensity(0.65f) }
            focused { lightingIntensity(0.60f) }
            pressed {
                animate(
                    toSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
                    fromSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMediumLow),
                ) {
                    scale(0.92f)
                    lightingIntensity(0.96f)
                    refractionMultiplier(if (isFrosted) 1.05f else 1.22f)
                    whitePointDelta(0.08f)
                }
            }
        }
    }

    val searchPlaceholder = when {
        compact -> "Search"
        activeTab == DockTab.Contacts -> "Search contacts"
        else -> "Search conversations"
    }

    val dockContentHaze = rememberHazeState()
    val dockContentInput = remember(dockContentHaze) {
        HazeInput.Sources(state = dockContentHaze, retention = HazeSourceRetention.ClearWhenUnavailable)
    }

    var trackWidthPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var hovering by remember { mutableStateOf(false) }
    var hoveredSlot by remember { mutableIntStateOf(-1) }
    var lastHapticSlot by remember { mutableIntStateOf(activeTab.ordinal) }
    var pointerBiasX by remember { mutableFloatStateOf(0f) }
    var pointerBiasY by remember { mutableFloatStateOf(-0.35f) }
    val slotPosition = remember { Animatable(activeTab.ordinal.toFloat()) }
    val velocityStretch = remember { Animatable(0f) }
    val dockInteraction = remember { MutableInteractionSource() }
    val searchInteraction = remember { MutableInteractionSource() }

    val tabCount = DockTab.entries.size
    LaunchedEffect(activeTab, dragging, animationsEnabled) {
        if (!dragging) {
            val target = activeTab.ordinal.toFloat()
            val delta = abs(target - slotPosition.value)
            if (!animationsEnabled || delta <= 0.005f) {
                slotPosition.snapTo(target)
                velocityStretch.snapTo(0f)
            } else {
                launch {
                    velocityStretch.animateTo(
                        targetValue = (delta * 0.14f).coerceAtMost(0.20f),
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
                    )
                    velocityStretch.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
                    )
                }
                slotPosition.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 380f),
                )
            }
        }
    }

    val liftProgress by animateFloatAsState(
        targetValue = when {
            dragging -> 1f
            hovering -> 0.58f
            else -> 0f
        },
        animationSpec = if (animationsEnabled) spring(dampingRatio = 0.78f, stiffness = 420f) else tween(0),
        label = "Dock lens lift",
    )

    val lensStyle = remember(colours.primary, colours.surface) {
        GlassStyle.clear.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            val lift = liftProgress.coerceIn(0f, 1f)
            val motion = (abs(velocityStretch.value) * 4.2f).coerceIn(0f, 1f)
            val activeEnergy = maxOf(lift, motion)
            optics {
                copy(
                    refractionDisplacement = (12f + 16f * activeEnergy).dp,
                    refractionProfile = RefractionProfile.Edge((10f + 9f * activeEnergy).dp),
                    refractionStrength = 0.58f + 0.36f * activeEnergy,
                )
            }
            tint(
                lerp(
                    colours.primary.copy(alpha = 0.16f),
                    colours.surface.copy(alpha = 0.12f),
                    activeEnergy,
                ),
            )
            specularIntensity(0.48f + 0.44f * activeEnergy)
            ambientResponse(0.22f + 0.38f * activeEnergy)
            chromaticAberrationMode(ChromaticAberrationMode.Simple)
            chromaticAberrationStrength(0.06f + 0.20f * activeEnergy)
            edgeShadow(Color.Black.copy(alpha = 0.16f + 0.16f * activeEnergy))
            lightPosition(BiasAlignment(pointerBiasX.coerceIn(-1f, 1f), pointerBiasY.coerceIn(-1f, 1f)))
        }
    }

    AnimatedContent(
        targetState = searching,
        modifier = modifier
            .fillMaxWidth()
            .hazeGlassContainer(
                mergeDistance = 16.dp,
                memberTransitionSpec = morphSpec,
            ),
        transitionSpec = {
            if (targetState) {
                (fadeIn(tween(durationMillis = 190, delayMillis = 55)) +
                    scaleIn(initialScale = 0.96f, transformOrigin = TransformOrigin(1f, 0.5f), animationSpec = morphSpec))
                    .togetherWith(
                        fadeOut(tween(durationMillis = 120)) +
                            scaleOut(targetScale = 0.92f, transformOrigin = TransformOrigin(0f, 0.5f), animationSpec = tween(140)),
                    )
                    .using(
                        SizeTransform(clip = false) { _, _ ->
                            spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                        },
                    )
            } else {
                (fadeIn(tween(durationMillis = 190, delayMillis = 45)) +
                    scaleIn(initialScale = 0.94f, transformOrigin = TransformOrigin(0f, 0.5f), animationSpec = morphSpec))
                    .togetherWith(
                        fadeOut(tween(durationMillis = 110)) +
                            scaleOut(targetScale = 0.94f, transformOrigin = TransformOrigin(1f, 0.5f), animationSpec = tween(130)),
                    )
                    .using(
                        SizeTransform(clip = false) { _, _ ->
                            spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                        },
                    )
            }
        },
        contentAlignment = Alignment.CenterEnd,
        label = "Dock search takeover",
    ) { isSearching ->
        if (isSearching) {
            Row(
                Modifier.fillMaxWidth().height(60.dp)
                    .hazeGlass(
                        input = input,
                        style = outerCapsuleStyle,
                        memberTransition = GlassMemberTransition.MatchedGeometry,
                        groupKey = "search-bar",
                    )
                    .clip(GlassPill)
                    .background(dockBackdropTint)
                    .then(if (dockBorder != null) Modifier.border(0.9.dp, dockBorder, GlassPill) else Modifier)
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(Symbol.Search, null, colours.onSurface)
                Field(
                    state = queryState,
                    hint = "Search conversations",
                    modifier = Modifier.weight(1f).padding(start = 10.dp).focusRequester(searchFocus),
                    singleLine = true,
                    placeholder = searchPlaceholder,
                    placeholderColour = colours.onSurface.copy(alpha = 0.78f),
                )
                val closeInteraction = remember { MutableInteractionSource() }
                val closePressed by closeInteraction.collectIsPressedAsState()
                val closeScale by animateFloatAsState(
                    targetValue = if (closePressed) 0.88f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                    label = "Search close scale",
                )
                Box(
                    Modifier.size(48.dp)
                        .graphicsLayer {
                            scaleX = closeScale
                            scaleY = closeScale
                        }
                        .clip(CircleShape)
                        .clickable(interactionSource = closeInteraction, indication = null) {
                            queryState.clearText()
                            onCloseSearch()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(Symbol.Close, "Close search", colours.onBackground)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Main 3-tab refractive dock capsule
                Box(
                    Modifier.weight(1f).height(62.dp)
                        .hazeGlass(
                            input = input,
                            style = outerCapsuleStyle,
                            interactionSource = dockInteraction,
                            interactionTransformTarget = GlassTransformTarget.MaterialOnly,
                            interactionTransformPivot = GlassTransformPivot.Pointer,
                            memberTransition = GlassMemberTransition.MatchedGeometry,
                        )
                        .clip(GlassPill)
                        .background(dockBackdropTint)
                        .then(if (dockBorder != null) Modifier.border(0.9.dp, dockBorder, GlassPill) else Modifier)
                        .padding(4.dp)
                        .onSizeChanged { trackWidthPx = it.width }
                        .pointerInput(tabCount) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    when (event.type) {
                                        PointerEventType.Enter, PointerEventType.Move -> {
                                            val pos = event.changes.firstOrNull()?.position ?: continue
                                            if (trackWidthPx > 0) {
                                                val width = trackWidthPx.toFloat()
                                                pointerBiasX = ((pos.x / width) * 2f - 1f).coerceIn(-1f, 1f)
                                                pointerBiasY = ((pos.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                                                hoveredSlot = ((pos.x / width) * tabCount).toInt().coerceIn(0, tabCount - 1)
                                            }
                                            if (event.type == PointerEventType.Enter) hovering = true
                                        }
                                        PointerEventType.Exit -> {
                                            hovering = false
                                            hoveredSlot = -1
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(tabCount, activeTab, animationsEnabled) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val width = trackWidthPx.toFloat().coerceAtLeast(1f)
                                val slotWidth = width / tabCount
                                val pressInteraction = PressInteraction.Press(down.position)
                                dockInteraction.tryEmit(pressInteraction)

                                var isDragging = false
                                var lastX = down.position.x
                                var totalDx = 0f
                                var currentSlot = (down.position.x / slotWidth - 0.5f).coerceIn(0f, (tabCount - 1).toFloat())
                                lastHapticSlot = currentSlot.roundToInt().coerceIn(0, tabCount - 1)
                                pointerBiasX = ((down.position.x / width) * 2f - 1f).coerceIn(-1f, 1f)
                                pointerBiasY = ((down.position.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        val x = change.position.x
                                        val dx = x - lastX
                                        lastX = x
                                        totalDx += abs(dx)
                                        pointerBiasX = ((x / width) * 2f - 1f).coerceIn(-1f, 1f)
                                        pointerBiasY = ((change.position.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                                        if (!isDragging && totalDx > touchSlop) {
                                            isDragging = true
                                            dragging = true
                                        }
                                        if (isDragging) {
                                            change.consume()
                                            currentSlot = (x / slotWidth - 0.5f).coerceIn(0f, (tabCount - 1).toFloat())
                                            val nearest = currentSlot.roundToInt().coerceIn(0, tabCount - 1)
                                            if (nearest != lastHapticSlot) {
                                                lastHapticSlot = nearest
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            val stretch = if (animationsEnabled) (abs(dx) / slotWidth * 0.55f).coerceIn(0f, 0.22f) else 0f
                                            scope.launch {
                                                slotPosition.snapTo(currentSlot)
                                                velocityStretch.snapTo(stretch)
                                            }
                                        }
                                    }
                                    if (isDragging) {
                                        val chosen = currentSlot.roundToInt().coerceIn(0, tabCount - 1)
                                        dragging = false
                                        scope.launch {
                                            if (animationsEnabled) {
                                                velocityStretch.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 360f))
                                                slotPosition.animateTo(chosen.toFloat(), spring(dampingRatio = 0.74f, stiffness = 400f))
                                            } else {
                                                velocityStretch.snapTo(0f)
                                                slotPosition.snapTo(chosen.toFloat())
                                            }
                                        }
                                        onSelectTab(DockTab.entries[chosen])
                                    }
                                } finally {
                                    dragging = false
                                    dockInteraction.tryEmit(PressInteraction.Release(pressInteraction))
                                    scope.launch {
                                        if (animationsEnabled) {
                                            velocityStretch.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 360f))
                                        } else {
                                            velocityStretch.snapTo(0f)
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    val slotWidthDp = with(density) { (trackWidthPx.toFloat() / tabCount).toDp() }
                    val slotW = trackWidthPx.toFloat() / tabCount

                    // Soft hover pill under pointer when hovering a non-selected slot
                    if (trackWidthPx > 0 && hovering && hoveredSlot in 0 until tabCount && !dragging) {
                        Box(
                            Modifier.fillMaxHeight()
                                .offset { IntOffset((hoveredSlot * slotW).roundToInt(), 0) }
                                .width(slotWidthDp)
                                .clip(GlassPill)
                                .background(colours.onSurface.copy(alpha = 0.06f)),
                        )
                    }

                    // Crisp base selection pill behind the active tab label
                    if (trackWidthPx > 0) {
                        Box(
                            Modifier.fillMaxHeight()
                                .offset { IntOffset((slotPosition.value * slotW).roundToInt(), 0) }
                                .width(slotWidthDp)
                                .graphicsLayer {
                                    val s = velocityStretch.value
                                    scaleX = 1f + s
                                    scaleY = 1f - s * 0.24f + liftProgress * 0.04f
                                    transformOrigin = TransformOrigin.Center
                                }
                                .clip(GlassPill)
                                .background(colours.primary.copy(alpha = 0.18f)),
                        )
                    }

                    // Tab items layer — captured as source for the moving refractive lens droplet
                    Row(
                        Modifier.fillMaxSize().hazeSource(dockContentHaze),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DockTab.entries.forEachIndexed { index, tab ->
                            val isSelected = tab == activeTab
                            val displaySlot = if (dragging) slotPosition.value else activeTab.ordinal.toFloat()
                            val proximity = (1f - abs(displaySlot - index)).coerceIn(0f, 1f)
                            val fg = lerp(colours.onSurface.copy(alpha = 0.80f), colours.onBackground, proximity)
                            val iconTint = lerp(colours.onSurface.copy(alpha = 0.84f), colours.primary, proximity)

                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .clip(GlassPill)
                                    .semantics {
                                        selected = isSelected
                                        contentDescription = tab.accessibleLabel
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Tab,
                                        onClick = {
                                            if (active) {
                                                if (tab != activeTab) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelectTab(tab)
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (compact) {
                                    Glyph(tab.symbol, null, iconTint, size = 22.dp)
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.graphicsLayer {
                                            val boost = 1f + proximity * (if (dragging) 0.10f else 0.03f)
                                            scaleX = boost
                                            scaleY = boost
                                        },
                                    ) {
                                        Glyph(tab.symbol, null, iconTint, size = 20.dp)
                                        Text(
                                            tab.label,
                                            color = fg,
                                            style = type.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Moving refractive clear-glass droplet magnifying & dispersing the dock content underneath
                    if (trackWidthPx > 0) {
                        val energy = maxOf(liftProgress, abs(velocityStretch.value) * 4f)
                        if (energy > 0.02f) {
                            Box(
                                Modifier.fillMaxHeight()
                                    .offset { IntOffset((slotPosition.value * slotW).roundToInt(), 0) }
                                    .width(slotWidthDp)
                                    .graphicsLayer {
                                        val s = velocityStretch.value
                                        scaleX = 1f + s + liftProgress * 0.05f
                                        scaleY = 1f - s * 0.24f + liftProgress * 0.09f
                                        transformOrigin = TransformOrigin.Center
                                    }
                                    .hazeGlass(input = dockContentInput, style = lensStyle),
                            )
                        }
                    }
                }

                // Detached trailing Search orb
                Box(
                    Modifier.size(62.dp)
                        .clickable(
                            interactionSource = searchInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = { if (active) onStartSearch() },
                        )
                        .hazeGlass(
                            input = input,
                            style = searchOrbStyle,
                            interactionSource = searchInteraction,
                            interactionTransformTarget = GlassTransformTarget.MaterialAndContent,
                            interactionTransformPivot = GlassTransformPivot.Pointer,
                            memberTransition = GlassMemberTransition.MatchedGeometry,
                            groupKey = "search-bar",
                        )
                        .clip(GlassPill)
                        .background(dockBackdropTint)
                        .then(if (dockBorder != null) Modifier.border(0.9.dp, dockBorder, GlassPill) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(Symbol.Search, "Search", colours.onBackground, size = 23.dp)
                }
            }
        }
    }
}

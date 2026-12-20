package dev.glissend.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.ChromaticAberrationMode
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.SurfaceProfile
import dev.chrisbanes.haze.glass.hazeGlass
import dev.glissend.sms.MessageReaction
import dev.glissend.sms.extraReactionEmojis
import dev.glissend.sms.quickReactionEmojis
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageActionOverlay(
    input: HazeInput,
    visible: Boolean,
    message: TextMessage,
    reactions: List<MessageReaction>,
    isPinned: Boolean,
    canReact: Boolean,
    canCopy: Boolean,
    canDelete: Boolean,
    onReact: (String) -> Unit,
    onTogglePin: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (visible) BackHandler(onBack = onDismiss)
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val animationsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    LaunchedEffect(visible) {
        if (visible) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }

    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val isFrosted = LocalGlassAppearance.current == GlassAppearance.Frosted
    val myReaction = reactions.firstOrNull { it.outgoing }?.emoji
    var showMoreEmoji by remember(message.id, message.mms) { mutableStateOf(false) }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible) (if (isFrosted) 0.62f else 0.50f) else 0f,
        animationSpec = if (animationsEnabled) tween(if (visible) 220 else 170) else tween(0),
        label = "Overlay scrim",
    )

    val pillBacking = colours.surface.copy(alpha = if (isFrosted) 0.88f else 0.44f)
    val cardBacking = colours.surface.copy(alpha = if (isFrosted) 0.92f else 0.68f)
    val rimBrush = remember(isFrosted, colours.primary, colours.outlineVariant) {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (isFrosted) 0.28f else 0.36f),
                colours.primary.copy(alpha = 0.22f),
                colours.outlineVariant.copy(alpha = 0.44f),
            ),
        )
    }

    val pillStyle = remember(colours.surface, isFrosted) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = if (isFrosted) 0.72f else 0.32f))
            optics {
                copy(
                    blurRadius = OpticalSizeValue.Fixed(if (isFrosted) 26.dp else 18.dp),
                    refractionDisplacement = if (isFrosted) 12.dp else 26.dp,
                    refractionProfile = RefractionProfile.Edge(if (isFrosted) 10.dp else 20.dp),
                )
            }
            if (!isFrosted) {
                chromaticAberrationMode(ChromaticAberrationMode.Simple)
                chromaticAberrationStrength(0.12f)
            }
            specularIntensity(if (isFrosted) 0.48f else 0.70f)
            edgeShadow(Color.Black.copy(alpha = 0.30f))
        }
    }
    val cardStyle = remember(colours.surface, isFrosted) {
        GlassStyle.regular.then {
            shape(GlassPanelShape)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = if (isFrosted) 0.78f else 0.48f))
            optics {
                copy(
                    blurRadius = OpticalSizeValue.Fixed(if (isFrosted) 26.dp else 20.dp),
                    refractionDisplacement = if (isFrosted) 12.dp else 24.dp,
                    refractionProfile = RefractionProfile.Edge(if (isFrosted) 10.dp else 18.dp),
                )
            }
            specularIntensity(if (isFrosted) 0.44f else 0.62f)
            edgeShadow(Color.Black.copy(alpha = 0.28f))
        }
    }

    val bubbleScale = remember(visible) { Animatable(if (animationsEnabled && visible) 0.88f else 1f) }
    val pillProgress = remember(visible) { Animatable(if (animationsEnabled && visible) 0f else 1f) }
    val menuProgress = remember(visible) { Animatable(if (animationsEnabled && visible) 0f else 1f) }

    LaunchedEffect(visible) {
        if (visible && animationsEnabled) {
            launch {
                bubbleScale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 420f))
            }
            launch {
                pillProgress.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 360f))
            }
            launch {
                delay(35)
                menuProgress.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 390f))
            }
        }
    }

    val originX = if (message.outgoing) 1f else 0f

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .imePadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (canReact) {
                Row(
                    Modifier
                        .graphicsLayer {
                            val p = pillProgress.value
                            alpha = p.coerceIn(0f, 1f)
                            val s = 0.78f + 0.22f * p
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * 28f
                            transformOrigin = TransformOrigin(originX, 1f)
                        }
                        .hazeGlass(input = input, style = pillStyle)
                        .clip(GlassPill)
                        .background(pillBacking)
                        .border(0.9.dp, rimBrush, GlassPill)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    quickReactionEmojis.forEachIndexed { idx, emoji ->
                        val active = emoji == myReaction
                        val emojiPop = remember(visible) { Animatable(if (animationsEnabled && visible) 0f else 1f) }
                        LaunchedEffect(visible) {
                            if (visible && animationsEnabled) {
                                delay(idx * 22L)
                                emojiPop.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 460f))
                            }
                        }
                        val emojiInteraction = remember { MutableInteractionSource() }
                        val emojiPressed by emojiInteraction.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (emojiPressed) 1.24f else 1f,
                            animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
                            label = "Emoji press",
                        )
                        Box(
                            Modifier.size(42.dp)
                                .graphicsLayer {
                                    val p = emojiPop.value
                                    val s = (0.4f + 0.6f * p) * pressScale
                                    scaleX = s
                                    scaleY = s
                                    alpha = p.coerceIn(0f, 1f)
                                }
                                .clip(CircleShape)
                                .background(if (active) colours.primary.copy(alpha = 0.28f) else Color.Transparent)
                                .clickable(
                                    interactionSource = emojiInteraction,
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    onReact(emoji)
                                    onDismiss()
                                }
                                .semantics { contentDescription = "React $emoji" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(emoji, fontSize = 21.sp)
                        }
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (showMoreEmoji) colours.primary.copy(alpha = 0.24f) else Color.Transparent)
                            .clickable(role = Role.Button) { showMoreEmoji = !showMoreEmoji }
                            .semantics { contentDescription = "More reactions" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(Symbol.Plus, null, colours.onBackground, size = 18.dp)
                    }
                }
                AnimatedVisibility(
                    visible = showMoreEmoji,
                    enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = 420f)) +
                        fadeIn(tween(180)) +
                        scaleIn(initialScale = 0.90f, transformOrigin = TransformOrigin(originX, 0f)),
                    exit = shrinkVertically(tween(150)) + fadeOut(tween(120)) + scaleOut(targetScale = 0.92f),
                ) {
                    FlowRow(
                        Modifier.widthIn(max = 310.dp)
                            .hazeGlass(input = input, style = cardStyle)
                            .clip(GlassPanelShape)
                            .background(cardBacking)
                            .border(0.9.dp, rimBrush, GlassPanelShape)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        extraReactionEmojis.forEach { emoji ->
                            val active = emoji == myReaction
                            Box(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(if (active) colours.primary.copy(alpha = 0.28f) else Color.Transparent)
                                    .clickable(role = Role.Button) {
                                        onReact(emoji)
                                        onDismiss()
                                    }
                                    .semantics { contentDescription = "React $emoji" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(emoji, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }

            // Focused preview bubble springing in from its side
            val previewShape = if (message.outgoing) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
            else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
            val previewText = if (message.captionlessMedia && message.imageParts.isNotEmpty()) {
                if (message.imageParts.size == 1) "Photo" else "${message.imageParts.size} photos"
            } else message.body
            Text(
                previewText,
                Modifier.widthIn(max = 290.dp)
                    .graphicsLayer {
                        val s = bubbleScale.value
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(originX, 0.5f)
                    }
                    .clip(previewShape)
                    .background(if (message.outgoing) colours.primary else colours.surface)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                color = if (message.outgoing) colours.onPrimary else colours.onSurface,
                style = type.bodyLarge,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )

            // Action menu card gliding out beneath the bubble
            Column(
                Modifier.widthIn(min = 240.dp, max = 290.dp)
                    .graphicsLayer {
                        val p = menuProgress.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.88f + 0.12f * p
                        scaleX = s
                        scaleY = s
                        translationY = (1f - p) * -22f
                        transformOrigin = TransformOrigin(originX, 0f)
                    }
                    .hazeGlass(input = input, style = cardStyle)
                    .clip(GlassPanelShape)
                    .background(cardBacking)
                    .border(0.9.dp, rimBrush, GlassPanelShape)
                    .padding(vertical = 6.dp),
            ) {
                OverlayActionRow(
                    label = if (isPinned) "Unpin message" else "Pin message",
                    symbol = Symbol.Pin,
                    colour = colours.onBackground,
                    onClick = { onTogglePin(); onDismiss() },
                )
                if (canCopy) {
                    HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.35f), modifier = Modifier.padding(horizontal = 14.dp))
                    OverlayActionRow(
                        label = "Copy",
                        symbol = Symbol.Copy,
                        colour = colours.onBackground,
                        onClick = { onCopy(); onDismiss() },
                    )
                }
                if (canDelete) {
                    HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.35f), modifier = Modifier.padding(horizontal = 14.dp))
                    OverlayActionRow(
                        label = "Delete message",
                        symbol = Symbol.Delete,
                        colour = colours.error,
                        onClick = { onDismiss(); onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayActionRow(
    label: String,
    symbol: Symbol,
    colour: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "Overlay action press",
    )
    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(symbol, null, colour, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Text(label, color = colour, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ReactionBadges(
    input: HazeInput,
    reactions: List<MessageReaction>,
    outgoing: Boolean,
    canToggle: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (reactions.isEmpty()) return
    val colours = MaterialTheme.colorScheme
    val isFrosted = LocalGlassAppearance.current == GlassAppearance.Frosted
    var detailsOpen by remember { mutableStateOf(false) }
    val grouped = remember(reactions) {
        reactions.groupBy { it.emoji }.entries.map { (emoji, items) ->
            Triple(emoji, items.size, items.any { it.outgoing })
        }
    }
    val badgeStyle = remember(colours.surface, isFrosted) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = if (isFrosted) 0.88f else 0.74f))
            optics {
                copy(
                    blurRadius = OpticalSizeValue.Fixed(if (isFrosted) 20.dp else 10.dp),
                    refractionDisplacement = 12.dp,
                    refractionProfile = RefractionProfile.Edge(8.dp),
                )
            }
            specularIntensity(0.58f)
            edgeShadow(Color.Black.copy(alpha = 0.24f))
        }
    }
    Box(modifier) {
        AnimatedContent(
            targetState = grouped,
            transitionSpec = {
                (scaleIn(initialScale = 0.45f, animationSpec = spring(dampingRatio = 0.58f, stiffness = 440f)) + fadeIn(tween(160)))
                    .togetherWith(scaleOut(targetScale = 0.55f) + fadeOut(tween(120)))
            },
            label = "Reaction badge pop",
        ) { current ->
            Row(
                Modifier.hazeGlass(input = input, style = badgeStyle)
                    .clip(GlassPill)
                    .background(colours.surface.copy(alpha = if (isFrosted) 0.92f else 0.84f))
                    .border(
                        width = 1.dp,
                        color = if (current.any { it.third }) colours.primary.copy(alpha = 0.72f) else colours.outlineVariant.copy(alpha = 0.65f),
                        shape = GlassPill,
                    )
                    .clickable { detailsOpen = true }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                current.forEach { (emoji, count, mine) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(emoji, fontSize = 13.sp)
                        if (count > 1) {
                            Spacer(Modifier.width(2.dp))
                            Text(
                                count.toString(),
                                color = if (mine) colours.primary else colours.onSurface,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
        GlassMenu(expanded = detailsOpen, dismiss = { detailsOpen = false }) {
            reactions.forEach { reaction ->
                val who = if (reaction.outgoing) "You" else "Contact"
                DropdownMenuItem(
                    text = {
                        Text(
                            "${reaction.emoji}  $who" + if (reaction.outgoing && canToggle) " (tap to remove)" else "",
                        )
                    },
                    onClick = {
                        detailsOpen = false
                        if (reaction.outgoing && canToggle) onToggle(reaction.emoji)
                    },
                )
            }
        }
    }
}

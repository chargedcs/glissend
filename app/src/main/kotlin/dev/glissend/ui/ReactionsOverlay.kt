package dev.glissend.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageActionOverlay(
    input: HazeInput,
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
    BackHandler(onBack = onDismiss)
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val myReaction = reactions.firstOrNull { it.outgoing }?.emoji
    var showMoreEmoji by remember { mutableStateOf(false) }

    val pillStyle = remember(colours.surface) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = 0.84f))
            optics {
                copy(
                    blurRadius = OpticalSizeValue.Fixed(20.dp),
                    refractionDisplacement = 24.dp,
                    refractionProfile = RefractionProfile.Edge(18.dp),
                )
            }
            chromaticAberrationMode(ChromaticAberrationMode.Simple)
            chromaticAberrationStrength(0.10f)
            specularIntensity(0.66f)
            edgeShadow(Color.Black.copy(alpha = 0.30f))
        }
    }
    val cardStyle = remember(colours.surface) {
        GlassStyle.regular.then {
            shape(GlassPanelShape)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = 0.90f))
            optics {
                copy(
                    blurRadius = OpticalSizeValue.Fixed(20.dp),
                    refractionDisplacement = 22.dp,
                    refractionProfile = RefractionProfile.Edge(16.dp),
                )
            }
            specularIntensity(0.54f)
            edgeShadow(Color.Black.copy(alpha = 0.28f))
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f))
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
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + scaleIn(initialScale = 0.85f, animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)),
                    exit = fadeOut() + scaleOut(targetScale = 0.88f),
                ) {
                    Row(
                        Modifier.hazeGlass(input = input, style = pillStyle)
                            .clip(GlassPill)
                            .background(colours.surface.copy(alpha = 0.88f))
                            .border(0.8.dp, colours.outlineVariant.copy(alpha = 0.48f), GlassPill)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        quickReactionEmojis.forEach { emoji ->
                            val active = emoji == myReaction
                            Box(
                                Modifier.size(42.dp).clip(CircleShape)
                                    .background(if (active) colours.primary.copy(alpha = 0.28f) else Color.Transparent)
                                    .clickable(role = Role.Button) {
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
                }
                AnimatedVisibility(visible = showMoreEmoji) {
                    FlowRow(
                        Modifier.widthIn(max = 310.dp)
                            .hazeGlass(input = input, style = cardStyle)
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

            // Focused preview bubble
            val previewShape = if (message.outgoing) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
            else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
            val previewText = if (message.captionlessMedia && message.imageParts.isNotEmpty()) {
                if (message.imageParts.size == 1) "Photo" else "${message.imageParts.size} photos"
            } else message.body
            Text(
                previewText,
                Modifier.widthIn(max = 290.dp).clip(previewShape)
                    .background(if (message.outgoing) colours.primary else colours.surface)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                color = if (message.outgoing) colours.onPrimary else colours.onSurface,
                style = type.bodyLarge,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )

            // Action menu card
            Column(
                Modifier.widthIn(min = 240.dp, max = 290.dp)
                    .hazeGlass(input = input, style = cardStyle)
                    .clip(GlassPanelShape)
                    .background(colours.surface.copy(alpha = 0.92f))
                    .border(0.8.dp, colours.outlineVariant.copy(alpha = 0.48f), GlassPanelShape)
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
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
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
    var detailsOpen by remember { mutableStateOf(false) }
    val grouped = remember(reactions) {
        reactions.groupBy { it.emoji }.entries.map { (emoji, items) ->
            Triple(emoji, items.size, items.any { it.outgoing })
        }
    }
    val badgeStyle = remember(colours.surface) {
        GlassStyle.regular.then {
            shape(GlassPill)
            surfaceProfile(SurfaceProfile.Squircle)
            tint(colours.surface.copy(alpha = 0.90f))
            optics { copy(refractionDisplacement = 12.dp, refractionProfile = RefractionProfile.Edge(8.dp)) }
            specularIntensity(0.58f)
            edgeShadow(Color.Black.copy(alpha = 0.24f))
        }
    }
    Box(modifier) {
        Row(
            Modifier.hazeGlass(input = input, style = badgeStyle)
                .clip(GlassPill)
                .background(colours.surface.copy(alpha = 0.92f))
                .border(
                    width = 1.dp,
                    color = if (grouped.any { it.third }) colours.primary.copy(alpha = 0.72f) else colours.outlineVariant.copy(alpha = 0.65f),
                    shape = GlassPill,
                )
                .clickable { detailsOpen = true }
                .padding(horizontal = 8.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            grouped.forEach { (emoji, count, mine) ->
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

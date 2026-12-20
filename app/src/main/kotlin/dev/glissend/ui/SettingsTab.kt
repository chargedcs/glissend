package dev.glissend.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.glissend.BuildConfig

private const val SOURCE_REPO_URL = "https://worktree.ca/charged/glissend"
private const val SOURCE_MIRROR_URL = "https://github.com/chargedcs/glissend"

@Composable
internal fun SettingsTab(
    wallpaperAccent: Boolean,
    onWallpaperAccentChange: (Boolean) -> Unit,
    glassAppearance: GlassAppearance,
    onGlassAppearanceChange: (GlassAppearance) -> Unit,
    hideContactNames: Boolean,
    changeHideContactNames: (Boolean) -> Unit,
    hideContactPhotos: Boolean,
    changeHideContactPhotos: (Boolean) -> Unit,
    contactsPermissionGranted: Boolean,
    onRequestContactsPermission: () -> Unit,
    contactsDenied: Boolean,
    onOpenLink: (String) -> Unit,
    topPadding: Dp,
    listState: LazyListState = rememberLazyListState(),
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val sectionHeading = Modifier.semantics { heading() }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topPadding, bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "settings-heading") {
            Text(
                "Settings",
                style = type.displaySmall,
                color = colours.onBackground,
                modifier = Modifier.padding(start = 3.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        item(key = "settings-appearance") {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colours.surface.copy(alpha = 0.56f))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text("Appearance", sectionHeading, color = colours.onSurfaceVariant, style = type.labelMedium)
                Spacer(Modifier.height(6.dp))
                Column(Modifier.selectableGroup()) {
                    for (wallpaper in listOf(false, true)) {
                        SettingsRadioRow(
                            label = if (wallpaper) "Wallpaper theme" else "Glissend green",
                            selected = wallpaper == wallpaperAccent,
                            onSelect = { onWallpaperAccentChange(wallpaper) },
                        )
                        if (!wallpaper) {
                            HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = colours.outlineVariant.copy(alpha = 0.6f),
                )
                Text("Glass style", sectionHeading, color = colours.onSurfaceVariant, style = type.labelMedium)
                Spacer(Modifier.height(6.dp))
                Column(Modifier.selectableGroup()) {
                    SettingsRadioRow(
                        label = "Liquid glass",
                        subtitle = "Clear refraction and luminous edges",
                        selected = glassAppearance == GlassAppearance.Liquid,
                        onSelect = { onGlassAppearanceChange(GlassAppearance.Liquid) },
                    )
                    HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                    SettingsRadioRow(
                        label = "Frosted glass",
                        subtitle = "Soft satin blur for high legibility",
                        selected = glassAppearance == GlassAppearance.Frosted,
                        onSelect = { onGlassAppearanceChange(GlassAppearance.Frosted) },
                    )
                }
            }
        }
        item(key = "settings-contacts") {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colours.surface.copy(alpha = 0.56f))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text("Contacts", sectionHeading, color = colours.onSurfaceVariant, style = type.labelMedium)
                Spacer(Modifier.height(6.dp))
                SettingsSwitch("Hide contact names", hideContactNames, changeHideContactNames)
                HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                SettingsSwitch("Hide contact photos", hideContactPhotos, changeHideContactPhotos)
                if (!contactsPermissionGranted) {
                    Text(
                        "Allow Contacts access to show contact names and photos.",
                        Modifier.padding(top = 10.dp),
                        color = colours.onSurfaceVariant,
                        style = type.bodyMedium,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onRequestContactsPermission, shape = GlassPill) {
                        Text("Allow Contacts")
                    }
                } else if (contactsDenied) {
                    Text(
                        "Allow Contacts access in Android settings to show names and photos.",
                        Modifier.padding(top = 10.dp),
                        color = colours.onSurfaceVariant,
                        style = type.bodyMedium,
                    )
                }
            }
        }
        item(key = "settings-about") {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colours.surface.copy(alpha = 0.56f))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text("About", sectionHeading, color = colours.onSurfaceVariant, style = type.labelMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Glissend ${BuildConfig.VERSION_NAME}",
                    color = colours.onBackground,
                    style = type.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Glissend’s original code is dedicated to the public domain under the Unlicense. Third-party notices are included in this app.",
                    color = colours.onSurfaceVariant,
                    style = type.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(4.dp))
                SettingsLinkRow(
                    label = "Source Code",
                    url = SOURCE_REPO_URL,
                    onClick = { onOpenLink(SOURCE_REPO_URL) },
                )
                HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                SettingsLinkRow(
                    label = "Source Code (Mirror)",
                    url = SOURCE_MIRROR_URL,
                    onClick = { onOpenLink(SOURCE_MIRROR_URL) },
                )
            }
        }
    }
}

@Composable
private fun SettingsLinkRow(label: String, url: String, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val linkInteraction = remember { MutableInteractionSource() }
    val linkPressed by linkInteraction.collectIsPressedAsState()
    val linkScale by animateFloatAsState(
        targetValue = if (linkPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "About link press",
    )
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (linkScale != 1f) Modifier.graphicsLayer {
                    scaleX = linkScale
                    scaleY = linkScale
                } else Modifier,
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = linkInteraction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                .background(colours.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(Symbol.Link, null, colours.primary, size = 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = colours.onSurface, style = type.bodyLarge)
            Text(
                url,
                color = colours.primary,
                style = type.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsRadioRow(
    label: String,
    selected: Boolean,
    subtitle: String? = null,
    onSelect: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 460f),
        label = "Settings row press",
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(
                if (scale != 1f) Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                } else Modifier,
            )
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = colours.onSurface, style = type.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, color = colours.onSurfaceVariant, style = type.labelMedium)
            }
        }
        RadioButton(selected, onClick = null)
    }
}

@Composable
private fun SettingsSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    val colours = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 460f),
        label = "Settings switch press",
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(
                if (scale != 1f) Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                } else Modifier,
            )
            .clip(RoundedCornerShape(14.dp))
            .toggleable(checked, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = change)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f).padding(end = 12.dp),
            color = colours.onSurface,
            style = MaterialTheme.typography.bodyLarge,
        )
        Switch(
            checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = colours.onSurfaceVariant,
                uncheckedTrackColor = colours.surface,
                uncheckedBorderColor = colours.onSurfaceVariant.copy(alpha = 0.7f),
            ),
        )
    }
}

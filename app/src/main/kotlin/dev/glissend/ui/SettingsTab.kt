package dev.glissend.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsTab(
    wallpaperAccent: Boolean,
    onWallpaperAccentChange: (Boolean) -> Unit,
    contactNames: Boolean,
    changeContactNames: (Boolean) -> Unit,
    contactPhotos: Boolean,
    changeContactPhotos: (Boolean) -> Unit,
    contactsDenied: Boolean,
    topPadding: Dp,
) {
    val colours = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val sectionHeading = Modifier.semantics { heading() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 21.dp, end = 21.dp, top = topPadding, bottom = 112.dp),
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
                        val selected = wallpaper == wallpaperAccent
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .selectable(selected, role = Role.RadioButton) { onWallpaperAccentChange(wallpaper) }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (wallpaper) "Wallpaper theme" else "Glissend green",
                                Modifier.weight(1f).padding(end = 12.dp),
                                color = colours.onSurface,
                                style = type.bodyLarge,
                            )
                            RadioButton(selected, onClick = null)
                        }
                        if (!wallpaper) {
                            HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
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
                SettingsSwitch("Contact names", contactNames, changeContactNames)
                HorizontalDivider(color = colours.outlineVariant.copy(alpha = 0.5f))
                SettingsSwitch("Contact photos", contactPhotos, changeContactPhotos)
                if (contactsDenied) {
                    Text(
                        "Allow Contacts access in Android settings to show names and photos.",
                        Modifier.padding(top = 10.dp),
                        color = colours.onSurfaceVariant,
                        style = type.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = change)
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

package dev.glissend.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsDialog(
    wallpaperAccent: Boolean,
    onWallpaperAccentChange: (Boolean) -> Unit,
    contactNames: Boolean,
    changeContactNames: (Boolean) -> Unit,
    contactPhotos: Boolean,
    changeContactPhotos: (Boolean) -> Unit,
    contactsDenied: Boolean,
    dismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val heading = Modifier.semantics { heading() }
    AlertDialog(
        onDismissRequest = dismiss,
        shape = GlassPanelShape,
        containerColor = glassPanelColor(),
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Accent colour", heading, color = colors.onSurfaceVariant, style = type.labelMedium)
                Column(Modifier.selectableGroup()) {
                    for (wallpaper in listOf(false, true)) {
                        val selected = wallpaper == wallpaperAccent
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton) { onWallpaperAccentChange(wallpaper) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (wallpaper) "Wallpaper accent" else "Glissend green",
                                Modifier.weight(1f).padding(end = 12.dp), color = colors.onSurface, style = type.bodyLarge,
                            )
                            RadioButton(selected, onClick = null)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant)
                Text("Contacts", heading, color = colors.onSurfaceVariant, style = type.labelMedium)
                ContactSwitch("Contact names", contactNames, changeContactNames)
                ContactSwitch("Contact photos", contactPhotos, changeContactPhotos)
                if (contactsDenied) {
                    Text(
                        "Allow Contacts access in Android settings to show names and photos.",
                        Modifier.padding(top = 8.dp), color = colors.onSurfaceVariant, style = type.bodyMedium,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Done") } },
    )
}

@Composable
private fun ContactSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, Modifier.weight(1f).padding(end = 12.dp),
            color = colors.onSurface, style = MaterialTheme.typography.bodyLarge,
        )
        Switch(
            checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = colors.onSurfaceVariant,
                uncheckedTrackColor = colors.surface,
                uncheckedBorderColor = colors.onSurfaceVariant.copy(alpha = 0.7f),
            ),
        )
    }
}

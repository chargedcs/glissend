package dev.glissend.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import dev.gliss.ui.SettingsLink
import dev.gliss.ui.SettingsTabLayout
import dev.glissend.BuildConfig

private val GlissendSourceLinks = listOf(
    SettingsLink("Source Code", "https://worktree.ca/charged/glissend"),
    SettingsLink("Source Code (Mirror)", "https://github.com/chargedcs/glissend"),
)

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
    SettingsTabLayout(
        appName = "Glissend",
        versionName = BuildConfig.VERSION_NAME,
        defaultThemeLabel = "Glissend green",
        aboutDescription = "Glissend’s original code is dedicated to the public domain under the Unlicense. Third-party notices are included in this app.",
        sourceLinks = GlissendSourceLinks,
        wallpaperAccent = wallpaperAccent,
        onWallpaperAccentChange = onWallpaperAccentChange,
        glassAppearance = glassAppearance,
        onGlassAppearanceChange = onGlassAppearanceChange,
        hideContactNames = hideContactNames,
        changeHideContactNames = changeHideContactNames,
        hideContactPhotos = hideContactPhotos,
        changeHideContactPhotos = changeHideContactPhotos,
        contactsPermissionGranted = contactsPermissionGranted,
        onRequestContactsPermission = onRequestContactsPermission,
        contactsDenied = contactsDenied,
        onOpenLink = onOpenLink,
        topPadding = topPadding,
        listState = listState,
    )
}

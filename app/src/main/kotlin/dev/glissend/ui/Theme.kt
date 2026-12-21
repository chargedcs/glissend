package dev.glissend.ui

import androidx.compose.runtime.Composable
import dev.gliss.ui.GlissTheme

internal typealias GlassAppearance = dev.gliss.ui.GlassAppearance

internal val LocalWallpaperTheme get() = dev.gliss.ui.LocalWallpaperTheme
internal val LocalGlassAppearance get() = dev.gliss.ui.LocalGlassAppearance

@Composable
internal fun GlissendTheme(
    wallpaperAccent: Boolean,
    glassAppearance: GlassAppearance = GlassAppearance.Liquid,
    content: @Composable () -> Unit,
) {
    GlissTheme(
        wallpaperAccent = wallpaperAccent,
        glassAppearance = glassAppearance,
        content = content,
    )
}

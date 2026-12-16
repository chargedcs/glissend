package dev.glissend.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.glissend.R

private val Night = darkColorScheme(
    primary = Color(0xFF9BF2DD),
    onPrimary = Color(0xFF08392F),
    background = Color(0xFF071422),
    onBackground = Color(0xFFF1F7FC),
    surface = Color(0xFF13273A),
    onSurface = Color(0xFFF1F7FC),
    onSurfaceVariant = Color(0xFFA5B8CB),
    outlineVariant = Color(0xFF30475C),
    error = Color(0xFFFFB9B4),
)

private val Day = lightColorScheme(
    primary = Color(0xFF006652),
    onPrimary = Color.White,
    background = Color(0xFFEAF3F8),
    onBackground = Color(0xFF102133),
    surface = Color(0xFFF7FBFE),
    onSurface = Color(0xFF102133),
    onSurfaceVariant = Color(0xFF4C6379),
    outlineVariant = Color(0xFFBECDD9),
    error = Color(0xFFB3261E),
)

@Composable
internal fun GlissendTheme(wallpaperAccent: Boolean, content: @Composable () -> Unit) {
    val typography = remember {
        Typography(
            displaySmall = inter(41, 46, 665, 32f, -1.5f),
            headlineSmall = inter(24, 31, 640, 24f, -0.8f),
            titleMedium = inter(16, 22, 640, 16f, -0.3f),
            bodyLarge = inter(16, 23, 430, 16f),
            bodyMedium = inter(14, 20, 425, 14f),
            labelMedium = inter(12, 16, 580, 14f),
        )
    }
    val dark = isSystemInDarkTheme()
    val base = if (dark) Night else Day
    val colours = if (wallpaperAccent) {
        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        remember(context, configuration, dark) {
            val accent = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            base.copy(
                primary = accent.primary,
                onPrimary = accent.onPrimary,
                primaryContainer = accent.primaryContainer,
                onPrimaryContainer = accent.onPrimaryContainer,
                surfaceTint = accent.primary,
            )
        }
    } else base
    MaterialTheme(colorScheme = colours, typography = typography, content = content)
}

private fun inter(size: Int, leading: Int, weight: Int, opticalSize: Float, tracking: Float = 0f) =
    TextStyle(
        fontFamily = FontFamily(
            Font(
                R.font.inter,
                FontWeight(weight),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(weight),
                    FontVariation.Setting("opsz", opticalSize),
                ),
            ),
        ),
        fontWeight = FontWeight(weight),
        fontSize = size.sp,
        lineHeight = leading.sp,
        letterSpacing = tracking.sp,
    )

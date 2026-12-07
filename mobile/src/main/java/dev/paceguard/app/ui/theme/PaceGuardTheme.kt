package dev.paceguard.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

private fun PaceGuardPalette.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = elevatedSurface,
        onPrimaryContainer = accent,
        secondary = zone2,
        onSecondary = onAccent,
        secondaryContainer = elevatedSurface,
        onSecondaryContainer = textPrimary,
        background = canvas,
        onBackground = textPrimary,
        surface = surfaceCard,
        onSurface = textPrimary,
        surfaceVariant = elevatedSurface,
        onSurfaceVariant = textSecondary,
        outline = hairlineBorder,
        outlineVariant = hairlineBorder,
        error = zone5,
        onError = textPrimary
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = elevatedSurface,
        onPrimaryContainer = accent,
        secondary = zone2,
        onSecondary = onAccent,
        secondaryContainer = elevatedSurface,
        onSecondaryContainer = textPrimary,
        background = canvas,
        onBackground = textPrimary,
        surface = surfaceCard,
        onSurface = textPrimary,
        surfaceVariant = elevatedSurface,
        onSurfaceVariant = textSecondary,
        outline = hairlineBorder,
        outlineVariant = hairlineBorder,
        error = zone5,
        onError = onAccent
    )
}

private val PaceGuardShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

@Composable
fun PaceGuardTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    colorScheme: AppColorScheme = AppColorScheme.SIGNAL_LIME,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }
    val palette = PaceGuardPalette.resolve(isDark = isDark, scheme = colorScheme)
    PaceGuardColors.paletteState = palette

    CompositionLocalProvider(LocalPaceGuardPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toMaterialColorScheme(),
            typography = PaceGuardType.MaterialTypography,
            shapes = PaceGuardShapes,
            content = content
        )
    }
}

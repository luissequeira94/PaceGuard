package dev.paceguard.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PaceGuardDarkScheme = darkColorScheme(
    primary = PaceGuardColors.SignalLime,
    onPrimary = PaceGuardColors.SignalLimeInk,
    primaryContainer = PaceGuardColors.ElevatedSurface,
    onPrimaryContainer = PaceGuardColors.SignalLime,
    secondary = PaceGuardColors.Zone2,
    onSecondary = PaceGuardColors.SignalLimeInk,
    secondaryContainer = PaceGuardColors.ElevatedSurface,
    onSecondaryContainer = PaceGuardColors.TextPrimary,
    background = PaceGuardColors.Canvas,
    onBackground = PaceGuardColors.TextPrimary,
    surface = PaceGuardColors.SurfaceCard,
    onSurface = PaceGuardColors.TextPrimary,
    surfaceVariant = PaceGuardColors.ElevatedSurface,
    onSurfaceVariant = PaceGuardColors.TextSecondary,
    outline = PaceGuardColors.HairlineBorder,
    outlineVariant = PaceGuardColors.HairlineBorder,
    error = PaceGuardColors.Zone5,
    onError = PaceGuardColors.TextPrimary
)

private val PaceGuardShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

@Composable
fun PaceGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PaceGuardDarkScheme,
        typography = PaceGuardType.MaterialTypography,
        shapes = PaceGuardShapes,
        content = content
    )
}

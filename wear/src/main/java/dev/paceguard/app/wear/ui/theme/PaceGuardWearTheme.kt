package dev.paceguard.app.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography

object WearGuardColors {
    val BlackCanvas = Color(0xFF000000)
    val SurfaceCard = Color(0xFF13161C)
    val ElevatedSurface = Color(0xFF1B2028)
    val HairlineBorder = Color(0xFF262C36)

    val TextPrimary = Color(0xFFF3F5F7)
    val TextSecondary = Color(0xFF8E97A4)
    val TextMuted = Color(0xFF5D6673)

    val SignalLime = Color(0xFFC4F82A)
    val SignalLimeInk = Color(0xFF0B0D10)

    val Zone1 = Color(0xFF64748B)
    val Zone2 = Color(0xFF22D3EE)
    val Zone3 = Color(0xFFF59E0B)
    val Zone4 = Color(0xFFF97316)
    val Zone5 = Color(0xFFEF4444)

    fun zoneColor(zone: Int): Color = when (zone) {
        1 -> Zone1
        2 -> Zone2
        3 -> Zone3
        4 -> Zone4
        5 -> Zone5
        else -> TextMuted
    }
}

object WearGuardType {
    private val GeometricSans = FontFamily.SansSerif

    val MetricHeader = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.08.em,
        color = WearGuardColors.TextSecondary
    )

    val CockpitPrimary = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 44.sp,
        fontFeatureSettings = "tnum",
        color = WearGuardColors.TextPrimary
    )

    val CockpitSecondary = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
        color = WearGuardColors.TextPrimary
    )

    val CockpitSmall = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
        color = WearGuardColors.TextPrimary
    )

    val WearTypography = Typography(
        displayLarge = CockpitPrimary,
        titleMedium = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.04.em,
            color = WearGuardColors.TextPrimary
        ),
        bodyMedium = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = WearGuardColors.TextPrimary
        ),
        labelMedium = MetricHeader
    )
}

private val WearColorScheme = ColorScheme(
    primary = WearGuardColors.SignalLime,
    onPrimary = WearGuardColors.SignalLimeInk,
    primaryContainer = WearGuardColors.ElevatedSurface,
    onPrimaryContainer = WearGuardColors.SignalLime,
    secondary = WearGuardColors.Zone2,
    onSecondary = WearGuardColors.SignalLimeInk,
    secondaryContainer = WearGuardColors.SurfaceCard,
    onSecondaryContainer = WearGuardColors.TextPrimary,
    background = WearGuardColors.BlackCanvas,
    onBackground = WearGuardColors.TextPrimary,
    surfaceContainer = WearGuardColors.SurfaceCard,
    surfaceContainerLow = WearGuardColors.BlackCanvas,
    surfaceContainerHigh = WearGuardColors.ElevatedSurface,
    onSurface = WearGuardColors.TextPrimary,
    onSurfaceVariant = WearGuardColors.TextSecondary,
    outline = WearGuardColors.HairlineBorder,
    outlineVariant = WearGuardColors.HairlineBorder,
    error = WearGuardColors.Zone5,
    onError = WearGuardColors.TextPrimary
)

@Composable
fun PaceGuardWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WearColorScheme,
        typography = WearGuardType.WearTypography,
        content = content
    )
}

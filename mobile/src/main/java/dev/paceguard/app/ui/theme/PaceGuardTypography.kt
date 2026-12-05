package dev.paceguard.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

object PaceGuardType {
    private val GeometricSans = FontFamily.SansSerif

    val MetricHeader = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.08.em,
        color = PaceGuardColors.TextSecondary
    )

    val SectionHeader = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.08.em,
        color = PaceGuardColors.TextSecondary
    )

    val NumericDisplay = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        fontFeatureSettings = "tnum",
        color = PaceGuardColors.TextPrimary
    )

    val NumericLarge = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        fontFeatureSettings = "tnum",
        color = PaceGuardColors.TextPrimary
    )

    val NumericCard = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum",
        color = PaceGuardColors.TextPrimary
    )

    val NumericMedium = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
        color = PaceGuardColors.TextPrimary
    )

    val NumericSmall = TextStyle(
        fontFamily = GeometricSans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
        color = PaceGuardColors.TextPrimary
    )

    val MaterialTypography = Typography(
        headlineMedium = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            color = PaceGuardColors.TextPrimary
        ),
        titleMedium = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            color = PaceGuardColors.TextPrimary
        ),
        bodyMedium = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = PaceGuardColors.TextPrimary
        ),
        bodySmall = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = PaceGuardColors.TextSecondary
        ),
        labelLarge = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.08.em
        ),
        labelMedium = MetricHeader,
        labelSmall = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.08.em,
            color = PaceGuardColors.TextMuted
        )
    )
}

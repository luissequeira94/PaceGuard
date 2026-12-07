package dev.paceguard.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

object PaceGuardType {
    private val GeometricSans = FontFamily.SansSerif

    val MetricHeader: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.05.em,
            color = PaceGuardColors.TextSecondary
        )

    val SectionHeader: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.05.em,
            color = PaceGuardColors.TextSecondary
        )

    val NumericDisplay: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            lineHeight = 46.sp,
            fontFeatureSettings = "tnum",
            color = PaceGuardColors.TextPrimary
        )

    val NumericLarge: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 31.sp,
            fontFeatureSettings = "tnum",
            color = PaceGuardColors.TextPrimary
        )

    val NumericCard: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 26.sp,
            fontFeatureSettings = "tnum",
            color = PaceGuardColors.TextPrimary
        )

    val NumericMedium: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 23.sp,
            fontFeatureSettings = "tnum",
            color = PaceGuardColors.TextPrimary
        )

    val NumericSmall: TextStyle
        get() = TextStyle(
            fontFamily = GeometricSans,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontFeatureSettings = "tnum",
            color = PaceGuardColors.TextPrimary
        )

    val MaterialTypography: Typography
        get() = Typography(
            headlineMedium = TextStyle(
                fontFamily = GeometricSans,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 29.sp,
                color = PaceGuardColors.TextPrimary
            ),
            titleMedium = TextStyle(
                fontFamily = GeometricSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                color = PaceGuardColors.TextPrimary
            ),
            bodyMedium = TextStyle(
                fontFamily = GeometricSans,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = PaceGuardColors.TextPrimary
            ),
            bodySmall = TextStyle(
                fontFamily = GeometricSans,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = PaceGuardColors.TextSecondary
            ),
            labelLarge = TextStyle(
                fontFamily = GeometricSans,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.05.em
            ),
            labelMedium = MetricHeader,
            labelSmall = TextStyle(
                fontFamily = GeometricSans,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.04.em,
                color = PaceGuardColors.TextMuted
            )
        )
}

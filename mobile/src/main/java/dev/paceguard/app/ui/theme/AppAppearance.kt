package dev.paceguard.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class AppThemeMode(val displayName: String) {
    SYSTEM("SYSTEM"),
    DARK("DARK"),
    LIGHT("LIGHT")
}

enum class AppColorScheme(val displayName: String) {
    SIGNAL_LIME("SIGNAL LIME"),
    COBALT_AERO("COBALT AERO"),
    EMBER_TRACK("EMBER TRACK"),
    CRIMSON_PACE("CRIMSON PACE"),
    EMERALD_TRAIL("EMERALD TRAIL"),
    ULTRAVIOLET("ULTRAVIOLET")
}

@Immutable
data class AppAppearanceConfig(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val colorScheme: AppColorScheme = AppColorScheme.SIGNAL_LIME
)

@Immutable
data class PaceGuardPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surfaceCard: Color,
    val elevatedSurface: Color,
    val hairlineBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val zone1: Color,
    val zone2: Color,
    val zone3: Color,
    val zone4: Color,
    val zone5: Color
) {
    companion object {
        fun resolve(isDark: Boolean, scheme: AppColorScheme): PaceGuardPalette {
            return if (isDark) resolveDark(scheme) else resolveLight(scheme)
        }

        private fun resolveDark(scheme: AppColorScheme): PaceGuardPalette {
            val z1 = Color(0xFF64748B)
            val z2 = Color(0xFF22D3EE)
            val z3 = Color(0xFFF59E0B)
            val z4 = Color(0xFFF97316)
            val z5 = Color(0xFFEF4444)
            val textPrimary = Color(0xFFF3F5F7)
            val textSecondary = Color(0xFFAAB3C0)
            val textMuted = Color(0xFF8A94A3)
            val darkInk = Color(0xFF0B0D10)

            return when (scheme) {
                AppColorScheme.SIGNAL_LIME -> PaceGuardPalette(
                    isDark = true,
                    canvas = Color(0xFF0B0D10),
                    surfaceCard = Color(0xFF13161C),
                    elevatedSurface = Color(0xFF1B2028),
                    hairlineBorder = Color(0xFF262C36),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFFC4F82A),
                    onAccent = darkInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.COBALT_AERO -> PaceGuardPalette(
                    isDark = true,
                    canvas = Color(0xFF080E18),
                    surfaceCard = Color(0xFF0F1726),
                    elevatedSurface = Color(0xFF172338),
                    hairlineBorder = Color(0xFF23334F),
                    textPrimary = textPrimary,
                    textSecondary = Color(0xFFA8B7CE),
                    textMuted = Color(0xFF8396B4),
                    accent = Color(0xFF38BDF8),
                    onAccent = darkInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.EMBER_TRACK -> PaceGuardPalette(
                    isDark = true,
                    canvas = Color(0xFF110D0A),
                    surfaceCard = Color(0xFF1A1410),
                    elevatedSurface = Color(0xFF261D17),
                    hairlineBorder = Color(0xFF3A2C22),
                    textPrimary = textPrimary,
                    textSecondary = Color(0xFFC4B3A7),
                    textMuted = Color(0xFF9F8D80),
                    accent = Color(0xFFFB923C),
                    onAccent = darkInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.CRIMSON_PACE -> PaceGuardPalette(
                    isDark = true,
                    canvas = Color(0xFF120A0E),
                    surfaceCard = Color(0xFF1C1015),
                    elevatedSurface = Color(0xFF28171E),
                    hairlineBorder = Color(0xFF3C222D),
                    textPrimary = textPrimary,
                    textSecondary = Color(0xFFC8B0B9),
                    textMuted = Color(0xFFA38893),
                    accent = Color(0xFFFB7185),
                    onAccent = darkInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.EMERALD_TRAIL -> PaceGuardPalette(
                    isDark = true,
                    canvas = Color(0xFF08110E),
                    surfaceCard = Color(0xFF0F1B16),
                    elevatedSurface = Color(0xFF162720),
                    hairlineBorder = Color(0xFF223B31),
                    textPrimary = textPrimary,
                    textSecondary = Color(0xFFA7C2B6),
                    textMuted = Color(0xFF819E92),
                    accent = Color(0xFF34D399),
                    onAccent = darkInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.ULTRAVIOLET -> PaceGuardPalette(
                    isDark = true,
                    canvas = Color(0xFF0D0A16),
                    surfaceCard = Color(0xFF161124),
                    elevatedSurface = Color(0xFF201933),
                    hairlineBorder = Color(0xFF32274E),
                    textPrimary = textPrimary,
                    textSecondary = Color(0xFFB9B0CF),
                    textMuted = Color(0xFF9489B0),
                    accent = Color(0xFFC084FC),
                    onAccent = darkInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
            }
        }

        private fun resolveLight(scheme: AppColorScheme): PaceGuardPalette {
            val z1 = Color(0xFF475569)
            val z2 = Color(0xFF0891B2)
            val z3 = Color(0xFFD97706)
            val z4 = Color(0xFFEA580C)
            val z5 = Color(0xFFDC2626)
            val textPrimary = Color(0xFF0F172A)
            val textSecondary = Color(0xFF475569)
            val textMuted = Color(0xFF64748B)
            val whiteInk = Color(0xFFFFFFFF)

            return when (scheme) {
                AppColorScheme.SIGNAL_LIME -> PaceGuardPalette(
                    isDark = false,
                    canvas = Color(0xFFF3F6F2),
                    surfaceCard = Color(0xFFFFFFFF),
                    elevatedSurface = Color(0xFFE9EFE7),
                    hairlineBorder = Color(0xFFD2DDD0),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFF3F6212),
                    onAccent = whiteInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.COBALT_AERO -> PaceGuardPalette(
                    isDark = false,
                    canvas = Color(0xFFF1F5FB),
                    surfaceCard = Color(0xFFFFFFFF),
                    elevatedSurface = Color(0xFFE5EDF9),
                    hairlineBorder = Color(0xFFCCD9EE),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFF1D4ED8),
                    onAccent = whiteInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.EMBER_TRACK -> PaceGuardPalette(
                    isDark = false,
                    canvas = Color(0xFFFAF5F0),
                    surfaceCard = Color(0xFFFFFFFF),
                    elevatedSurface = Color(0xFFF4E9DF),
                    hairlineBorder = Color(0xFFE5D2C2),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFFC2410C),
                    onAccent = whiteInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.CRIMSON_PACE -> PaceGuardPalette(
                    isDark = false,
                    canvas = Color(0xFFFCF3F5),
                    surfaceCard = Color(0xFFFFFFFF),
                    elevatedSurface = Color(0xFFF8E6EA),
                    hairlineBorder = Color(0xFFEACCD3),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFFBE123C),
                    onAccent = whiteInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.EMERALD_TRAIL -> PaceGuardPalette(
                    isDark = false,
                    canvas = Color(0xFFF1F8F5),
                    surfaceCard = Color(0xFFFFFFFF),
                    elevatedSurface = Color(0xFFE3F1EB),
                    hairlineBorder = Color(0xFFC8E2D7),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFF047857),
                    onAccent = whiteInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
                AppColorScheme.ULTRAVIOLET -> PaceGuardPalette(
                    isDark = false,
                    canvas = Color(0xFFF6F3FC),
                    surfaceCard = Color(0xFFFFFFFF),
                    elevatedSurface = Color(0xFFECE6F8),
                    hairlineBorder = Color(0xFFD8CEEE),
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    textMuted = textMuted,
                    accent = Color(0xFF6D28D9),
                    onAccent = whiteInk,
                    zone1 = z1, zone2 = z2, zone3 = z3, zone4 = z4, zone5 = z5
                )
            }
        }
    }
}

val LocalPaceGuardPalette = staticCompositionLocalOf {
    PaceGuardPalette.resolve(isDark = true, scheme = AppColorScheme.SIGNAL_LIME)
}

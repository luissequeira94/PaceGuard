package dev.paceguard.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

object PaceGuardColors {
    internal var paletteState by mutableStateOf(
        PaceGuardPalette.resolve(isDark = true, scheme = AppColorScheme.SIGNAL_LIME)
    )

    val Canvas: Color get() = paletteState.canvas
    val SurfaceCard: Color get() = paletteState.surfaceCard
    val ElevatedSurface: Color get() = paletteState.elevatedSurface
    val HairlineBorder: Color get() = paletteState.hairlineBorder

    val TextPrimary: Color get() = paletteState.textPrimary
    val TextSecondary: Color get() = paletteState.textSecondary
    val TextMuted: Color get() = paletteState.textMuted

    val SignalLime: Color get() = paletteState.accent
    val SignalLimeInk: Color get() = paletteState.onAccent

    // Semantic Physiological Zone Colors (zone bars, status badges, live alerts ONLY)
    val Zone1: Color get() = paletteState.zone1 // Recovery - Slate
    val Zone2: Color get() = paletteState.zone2 // Aerobic Base - Cyan-Teal
    val Zone3: Color get() = paletteState.zone3 // Tempo - Amber
    val Zone4: Color get() = paletteState.zone4 // Threshold - Orange
    val Zone5: Color get() = paletteState.zone5 // Anaerobic - Crimson

    fun zoneColor(zone: Int): Color = when (zone) {
        1 -> Zone1
        2 -> Zone2
        3 -> Zone3
        4 -> Zone4
        5 -> Zone5
        else -> TextMuted
    }

    fun zoneLabel(zone: Int): String = when (zone) {
        1 -> "Z1 REC"
        2 -> "Z2 BASE"
        3 -> "Z3 TEMPO"
        4 -> "Z4 THRESH"
        5 -> "Z5 ANAEROBIC"
        else -> "Z0"
    }
}

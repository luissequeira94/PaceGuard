package dev.paceguard.app.ui.theme

import androidx.compose.ui.graphics.Color

object PaceGuardColors {
    val Canvas = Color(0xFF0B0D10)
    val SurfaceCard = Color(0xFF13161C)
    val ElevatedSurface = Color(0xFF1B2028)
    val HairlineBorder = Color(0xFF262C36)

    val TextPrimary = Color(0xFFF3F5F7)
    val TextSecondary = Color(0xFF8E97A4)
    val TextMuted = Color(0xFF5D6673)

    val SignalLime = Color(0xFFC4F82A)
    val SignalLimeInk = Color(0xFF0B0D10)

    // Semantic Physiological Zone Colors (zone bars, status badges, live alerts ONLY)
    val Zone1 = Color(0xFF64748B) // Recovery - Slate
    val Zone2 = Color(0xFF22D3EE) // Aerobic Base - Cyan-Teal
    val Zone3 = Color(0xFFF59E0B) // Tempo - Amber
    val Zone4 = Color(0xFFF97316) // Threshold - Orange
    val Zone5 = Color(0xFFEF4444) // Anaerobic - Crimson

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

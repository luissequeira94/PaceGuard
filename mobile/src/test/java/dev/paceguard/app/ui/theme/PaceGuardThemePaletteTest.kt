package dev.paceguard.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class PaceGuardThemePaletteTest {

    @Test
    fun `all color schemes resolve distinct light and dark palettes`() {
        val darkCanvases = AppColorScheme.entries.map { scheme ->
            PaceGuardPalette.resolve(isDark = true, scheme = scheme).canvas
        }.toSet()
        val lightCanvases = AppColorScheme.entries.map { scheme ->
            PaceGuardPalette.resolve(isDark = false, scheme = scheme).canvas
        }.toSet()

        assertEquals(AppColorScheme.entries.size, darkCanvases.size)
        assertEquals(AppColorScheme.entries.size, lightCanvases.size)
    }

    @Test
    fun `every scheme meets light and dark luminance bounds and WCAG AA text contrast`() {
        for (scheme in AppColorScheme.entries) {
            val dark = PaceGuardPalette.resolve(isDark = true, scheme = scheme)
            assertTrue("Dark canvas luminance too high for $scheme", dark.canvas.luminance() < 0.15f)
            assertTrue("Dark textPrimary/canvas contrast failed for $scheme", contrastRatio(dark.textPrimary, dark.canvas) >= 4.5f)
            assertTrue("Dark textPrimary/card contrast failed for $scheme", contrastRatio(dark.textPrimary, dark.surfaceCard) >= 4.5f)
            assertTrue("Dark onAccent/accent contrast failed for $scheme", contrastRatio(dark.onAccent, dark.accent) >= 4.5f)

            val light = PaceGuardPalette.resolve(isDark = false, scheme = scheme)
            assertTrue("Light canvas luminance too low for $scheme", light.canvas.luminance() > 0.85f)
            assertTrue("Light textPrimary/canvas contrast failed for $scheme", contrastRatio(light.textPrimary, light.canvas) >= 4.5f)
            assertTrue("Light textPrimary/card contrast failed for $scheme", contrastRatio(light.textPrimary, light.surfaceCard) >= 4.5f)
            assertTrue("Light onAccent/accent contrast failed for $scheme", contrastRatio(light.onAccent, light.accent) >= 4.5f)
        }
    }

    private fun contrastRatio(a: Color, b: Color): Float {
        val l1 = a.luminance()
        val l2 = b.luminance()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}

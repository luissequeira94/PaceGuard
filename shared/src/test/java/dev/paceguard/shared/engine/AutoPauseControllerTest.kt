package dev.paceguard.shared.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPauseControllerTest {

    @Test
    fun `does not auto-pause before initial movement and pauses after 5s continuous stop`() {
        val controller = AutoPauseController(stopThresholdMps = 0.5, resumeThresholdMps = 0.8, stopHoldMs = 5_000L)

        // Standing still before starting to move -> should NOT auto-pause
        assertEquals(AutoPauseAction.NONE, controller.evaluate(0L, enabled = true, isManuallyPaused = false, speedMps = 0.0, cadenceSpm = 0))
        assertEquals(AutoPauseAction.NONE, controller.evaluate(10_000L, enabled = true, isManuallyPaused = false, speedMps = 0.1, cadenceSpm = 0))
        assertFalse(controller.isAutoPaused)

        // Start running -> movement detected
        assertEquals(AutoPauseAction.NONE, controller.evaluate(11_000L, enabled = true, isManuallyPaused = false, speedMps = 2.8, cadenceSpm = 168))

        // Stop at crosswalk at 20s
        assertEquals(AutoPauseAction.NONE, controller.evaluate(20_000L, enabled = true, isManuallyPaused = false, speedMps = 0.2, cadenceSpm = 0))
        assertEquals(AutoPauseAction.NONE, controller.evaluate(24_000L, enabled = true, isManuallyPaused = false, speedMps = 0.1, cadenceSpm = 0))
        assertEquals(AutoPauseAction.AUTO_PAUSE, controller.evaluate(25_000L, enabled = true, isManuallyPaused = false, speedMps = 0.0, cadenceSpm = 0))
        assertTrue(controller.isAutoPaused)

        // Resume running
        assertEquals(AutoPauseAction.AUTO_RESUME, controller.evaluate(40_000L, enabled = true, isManuallyPaused = false, speedMps = 2.5, cadenceSpm = 160))
        assertFalse(controller.isAutoPaused)
    }

    @Test
    fun `respects manual pause and disabled setting`() {
        val controller = AutoPauseController()
        assertEquals(AutoPauseAction.NONE, controller.evaluate(0L, enabled = true, isManuallyPaused = false, speedMps = 3.0, cadenceSpm = 170))
        controller.onManualPauseStateChanged(true)
        assertEquals(AutoPauseAction.NONE, controller.evaluate(10_000L, enabled = true, isManuallyPaused = true, speedMps = 0.0, cadenceSpm = 0))
        assertFalse(controller.isAutoPaused)

        // Disabled auto-pause does nothing
        assertEquals(AutoPauseAction.NONE, controller.evaluate(20_000L, enabled = false, isManuallyPaused = false, speedMps = 0.0, cadenceSpm = 0))
        assertFalse(controller.isAutoPaused)
    }
}

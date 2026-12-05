package dev.paceguard.shared.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingCadenceEstimatorTest {

    @Test
    fun `estimates steady 160 spm across 10s window`() {
        val estimator = RollingCadenceEstimator()
        // 160 steps/min = 1 step every 375 ms
        for (i in 0..30) {
            estimator.onStep(i * 375L)
        }
        val spm = estimator.currentCadenceSpm(nowMs = 30 * 375L)
        assertTrue("Expected ~160 spm, got $spm", spm in 158..162)
    }

    @Test
    fun `returns zero after runner stops for more than 4 seconds`() {
        val estimator = RollingCadenceEstimator()
        for (i in 0..10) {
            estimator.onStep(i * 400L) // 150 spm
        }
        assertTrue(estimator.currentCadenceSpm(nowMs = 4_500L) > 140)
        // 5s after last step at 4000ms -> stale -> 0
        assertEquals(0, estimator.currentCadenceSpm(nowMs = 9_000L))
    }
}

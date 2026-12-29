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

    @Test
    fun `cumulative step counter estimates steady 150 spm in 2-second batches`() {
        val estimator = RollingCadenceEstimator()
        // 150 spm = 5 steps every 2 seconds
        var steps = 1_000L
        for (i in 0..5) {
            estimator.onCumulativeStepCount(timestampMs = i * 2_000L, totalSteps = steps)
            steps += 5L
        }
        val spm = estimator.currentCadenceSpm(nowMs = 10_000L)
        assertTrue("Expected ~150 spm, got $spm", spm in 148..152)

        // Stale after > 6 seconds without new counter update
        assertEquals(0, estimator.currentCadenceSpm(nowMs = 17_000L))
    }

    @Test
    fun `cumulative step counter rebaselines on reset or implausible jump and falls back to step detector`() {
        val estimator = RollingCadenceEstimator()
        estimator.onCumulativeStepCount(0L, 5_000L)
        estimator.onCumulativeStepCount(2_000L, 5_005L)
        assertEquals(150, estimator.currentCadenceSpm(2_000L))

        // Counter drops (sensor/device reset) -> clears old samples and re-baselines cleanly
        estimator.onCumulativeStepCount(4_000L, 10L)
        assertEquals(0, estimator.currentCadenceSpm(4_000L))
        estimator.onCumulativeStepCount(6_000L, 16L)
        assertEquals(180, estimator.currentCadenceSpm(6_000L))

        // Huge implausible jump (> 120 steps in single update) -> re-baselines cleanly
        estimator.onCumulativeStepCount(8_000L, 500L)
        assertEquals(0, estimator.currentCadenceSpm(8_000L))

        // Falls back to step detector timestamps when counter is stale
        for (i in 0..10) {
            estimator.onStep(20_000L + i * 400L) // 150 spm
        }
        val fallbackSpm = estimator.currentCadenceSpm(24_000L)
        assertTrue("Expected fallback ~150 spm, got $fallbackSpm", fallbackSpm in 145..155)
    }
}

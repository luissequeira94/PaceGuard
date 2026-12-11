package dev.paceguard.shared.engine

import java.util.ArrayDeque
import kotlin.math.roundToInt

/**
 * Rolling 10-second cadence estimator from step detector timestamps.
 */
class RollingCadenceEstimator(
    private val windowMs: Long = 10_000L,
    private val staleStepTimeoutMs: Long = 4_000L
) {
    private val stepTimestamps = ArrayDeque<Long>()

    @Synchronized
    fun onStep(timestampMs: Long) {
        if (stepTimestamps.isNotEmpty() && timestampMs < stepTimestamps.last()) {
            return
        }
        stepTimestamps.addLast(timestampMs)
        evictOld(timestampMs)
    }

    @Synchronized
    fun currentCadenceSpm(nowMs: Long): Int {
        evictOld(nowMs)
        if (stepTimestamps.size < 3) return 0
        val newest = stepTimestamps.last()
        if (nowMs - newest > staleStepTimeoutMs) return 0

        val oldest = stepTimestamps.first()
        val spanMs = newest - oldest
        if (spanMs < 1_000L) return 0

        val intervals = (stepTimestamps.size - 1).toDouble()
        return ((intervals / (spanMs / 1000.0)) * 60.0).roundToInt().coerceIn(0, 260)
    }

    @Synchronized
    fun reset() {
        stepTimestamps.clear()
    }

    private fun evictOld(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (stepTimestamps.isNotEmpty() && stepTimestamps.first() < cutoff) {
            stepTimestamps.removeFirst()
        }
    }
}

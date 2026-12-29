package dev.paceguard.shared.engine

import java.util.ArrayDeque
import kotlin.math.roundToInt

/**
 * Rolling 10-second cadence estimator backed primarily by hardware cumulative step counter
 * deltas (TYPE_STEP_COUNTER) with step detector timestamps (TYPE_STEP_DETECTOR) as fallback.
 */
class RollingCadenceEstimator(
    private val windowMs: Long = 10_000L,
    private val staleStepTimeoutMs: Long = 4_000L,
    private val counterStaleTimeoutMs: Long = 6_000L
) {
    private data class StepCounterSample(
        val timestampMs: Long,
        val totalSteps: Long
    )

    private val counterSamples = ArrayDeque<StepCounterSample>()
    private var lastCounterTimestampMs: Long = 0L
    private val stepTimestamps = ArrayDeque<Long>()

    @Synchronized
    fun onCumulativeStepCount(timestampMs: Long, totalSteps: Long) {
        if (totalSteps < 0L) return
        val last = counterSamples.peekLast()
        if (last != null) {
            if (timestampMs < last.timestampMs) {
                return
            }
            if (totalSteps < last.totalSteps || (totalSteps - last.totalSteps) > 120L) {
                // Hardware counter reset or implausible jump: re-baseline cleanly
                counterSamples.clear()
            } else if (totalSteps == last.totalSteps) {
                return
            }
        }
        counterSamples.addLast(StepCounterSample(timestampMs, totalSteps))
        lastCounterTimestampMs = timestampMs
        evictOldCounter(timestampMs)
    }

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
        evictOldCounter(nowMs)
        if (counterSamples.size >= 2) {
            val newest = counterSamples.last()
            if ((nowMs - newest.timestampMs) <= counterStaleTimeoutMs) {
                val oldest = counterSamples.first()
                val spanMs = newest.timestampMs - oldest.timestampMs
                val deltaSteps = newest.totalSteps - oldest.totalSteps
                if (spanMs >= 1_000L && deltaSteps > 0L) {
                    return ((deltaSteps.toDouble() / (spanMs / 1000.0)) * 60.0)
                        .roundToInt()
                        .coerceIn(0, 260)
                }
            }
        }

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
        counterSamples.clear()
        lastCounterTimestampMs = 0L
        stepTimestamps.clear()
    }

    private fun evictOldCounter(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (counterSamples.size > 2 && counterSamples.first().timestampMs < cutoff) {
            counterSamples.removeFirst()
        }
    }

    private fun evictOld(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (stepTimestamps.isNotEmpty() && stepTimestamps.first() < cutoff) {
            stepTimestamps.removeFirst()
        }
    }
}

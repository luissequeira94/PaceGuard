package dev.paceguard.shared.engine

import java.util.ArrayDeque

data class GpsFix(
    val lat: Double,
    val lon: Double,
    val accuracyMeters: Float,
    val timestampMs: Long,
    val speedMps: Float? = null
)

data class PaceSnapshot(
    val smoothedPaceSecPerKm: Int?,
    val smoothedSpeedMps: Double,
    val cumulativeDistanceMeters: Double,
    val acceptedFixes: Int,
    val rejectedFixes: Int,
    val lastDecision: String = "NONE"
)

/**
 * Rolling-window GPS pace smoother with accuracy, teleport-spike recovery, and GNSS Doppler fusion.
 */
class GpsPaceSmoother(
    private val windowMs: Long = 15_000L,
    private val dopplerWindowMs: Long = 6_000L,
    private val maxAccuracyMeters: Float = 15f,
    private val maxPlausibleSpeedMps: Double = 7.5,
    private val minMovingSpeedMps: Double = 0.5
) {
    private data class Segment(
        val timestampMs: Long,
        val distanceMeters: Double,
        val deltaMs: Long
    )

    private data class DopplerSample(
        val timestampMs: Long,
        val speedMps: Double
    )

    private val segments = ArrayDeque<Segment>()
    private val dopplerSamples = ArrayDeque<DopplerSample>()
    private var lastAcceptedFix: GpsFix? = null
    private var pendingReanchorFix: GpsFix? = null
    private var consecutiveSpikeRejects = 0
    private var cumulativeDistanceMeters = 0.0
    private var acceptedFixes = 0
    private var rejectedFixes = 0
    private var lastDecision: String = "NONE"

    @Synchronized
    fun onFix(fix: GpsFix): PaceSnapshot {
        if (fix.accuracyMeters <= 0f || fix.accuracyMeters > maxAccuracyMeters) {
            rejectedFixes++
            lastDecision = "REJECT_ACCURACY"
            evictExpired(fix.timestampMs)
            return currentSnapshot()
        }

        val prev = lastAcceptedFix
        if (prev == null) {
            lastAcceptedFix = fix
            pendingReanchorFix = null
            consecutiveSpikeRejects = 0
            acceptedFixes++
            lastDecision = "FIRST_ANCHOR"
            recordDoppler(fix)
            return currentSnapshot()
        }

        val deltaMs = fix.timestampMs - prev.timestampMs
        if (deltaMs <= 0L) {
            rejectedFixes++
            lastDecision = "REJECT_NON_MONOTONIC"
            return currentSnapshot()
        }

        val segmentDist = RunningAnalyticsMath.haversineMeters(
            prev.lat, prev.lon, fix.lat, fix.lon
        )
        val segmentSpeedMps = segmentDist / (deltaMs / 1000.0)

        if (segmentSpeedMps > maxPlausibleSpeedMps) {
            // Check if incoming fixes are mutually consistent to recover from a stale initial anchor
            val pending = pendingReanchorFix
            if (pending != null) {
                val pendingDeltaMs = fix.timestampMs - pending.timestampMs
                val pendingDist = RunningAnalyticsMath.haversineMeters(
                    pending.lat, pending.lon, fix.lat, fix.lon
                )
                val pendingSpeed = if (pendingDeltaMs > 0L) pendingDist / (pendingDeltaMs / 1000.0) else Double.MAX_VALUE
                if (pendingSpeed <= maxPlausibleSpeedMps) {
                    consecutiveSpikeRejects++
                    pendingReanchorFix = fix
                } else {
                    pendingReanchorFix = fix
                    consecutiveSpikeRejects = 1
                }
            } else {
                pendingReanchorFix = fix
                consecutiveSpikeRejects = 1
            }

            if (consecutiveSpikeRejects >= 3) {
                lastAcceptedFix = fix
                pendingReanchorFix = null
                consecutiveSpikeRejects = 0
                acceptedFixes++
                lastDecision = "REANCHORED"
                recordDoppler(fix)
                evictExpired(fix.timestampMs)
                return currentSnapshot()
            }

            rejectedFixes++
            lastDecision = "REJECT_SPIKE"
            evictExpired(fix.timestampMs)
            return currentSnapshot()
        }

        val explicitStationaryDoppler = fix.speedMps != null &&
            fix.speedMps > 0f &&
            fix.speedMps < minMovingSpeedMps
        val driftCapMeters = fix.accuracyMeters.toDouble().coerceIn(4.0, 15.0)
        if (explicitStationaryDoppler && segmentDist <= driftCapMeters) {
            lastDecision = "STATIONARY_DRIFT"
            recordDoppler(fix)
            evictExpired(fix.timestampMs)
            return currentSnapshot()
        }

        val lowSpeedNoiseJitter = segmentSpeedMps < minMovingSpeedMps &&
            (fix.speedMps == null || fix.speedMps < minMovingSpeedMps) &&
            segmentDist < 3.0 &&
            deltaMs <= 5_000L
        if (lowSpeedNoiseJitter) {
            lastDecision = "STATIONARY_DRIFT"
            recordDoppler(fix)
            evictExpired(fix.timestampMs)
            return currentSnapshot()
        }

        lastAcceptedFix = fix
        pendingReanchorFix = null
        consecutiveSpikeRejects = 0
        acceptedFixes++
        lastDecision = "ACCEPTED"
        cumulativeDistanceMeters += segmentDist
        segments.addLast(Segment(fix.timestampMs, segmentDist, deltaMs))
        recordDoppler(fix)
        evictExpired(fix.timestampMs)
        return currentSnapshot()
    }

    @Synchronized
    fun currentSnapshot(nowMs: Long? = null): PaceSnapshot {
        if (nowMs != null) {
            evictExpired(nowMs)
        }
        var totalDist = 0.0
        var totalDeltaMs = 0L
        for (seg in segments) {
            totalDist += seg.distanceMeters
            totalDeltaMs += seg.deltaMs
        }
        val haversineSpeedMps = if (totalDeltaMs > 0L) totalDist / (totalDeltaMs / 1000.0) else 0.0
        val dopplerAvg = if (dopplerSamples.isNotEmpty()) {
            var sum = 0.0
            for (s in dopplerSamples) {
                sum += s.speedMps
            }
            sum / dopplerSamples.size
        } else {
            null
        }
        val effectiveDoppler = dopplerAvg?.takeIf {
            it >= 0.25 || haversineSpeedMps < minMovingSpeedMps
        }
        val speedMps = when {
            effectiveDoppler != null && totalDeltaMs >= 3_000L -> 0.55 * effectiveDoppler + 0.45 * haversineSpeedMps
            effectiveDoppler != null -> effectiveDoppler
            else -> haversineSpeedMps
        }
        val paceSecPerKm = if (speedMps >= minMovingSpeedMps) {
            RunningAnalyticsMath.speedToSecPerKm(speedMps)
        } else {
            null
        }
        return PaceSnapshot(
            smoothedPaceSecPerKm = paceSecPerKm,
            smoothedSpeedMps = speedMps,
            cumulativeDistanceMeters = cumulativeDistanceMeters,
            acceptedFixes = acceptedFixes,
            rejectedFixes = rejectedFixes,
            lastDecision = lastDecision
        )
    }

    /**
     * Clears the active GPS anchor and rolling velocity window without resetting accumulated
     * distance, preventing pause/resume teleport jumps.
     */
    @Synchronized
    fun clearAnchor() {
        lastAcceptedFix = null
        pendingReanchorFix = null
        consecutiveSpikeRejects = 0
        segments.clear()
        dopplerSamples.clear()
    }

    @Synchronized
    fun reset() {
        segments.clear()
        dopplerSamples.clear()
        lastAcceptedFix = null
        pendingReanchorFix = null
        consecutiveSpikeRejects = 0
        cumulativeDistanceMeters = 0.0
        acceptedFixes = 0
        rejectedFixes = 0
        lastDecision = "NONE"
    }

    private fun recordDoppler(fix: GpsFix) {
        val rawSpeed = fix.speedMps ?: return
        val speed = rawSpeed.toDouble()
        if (speed >= 0.0 && speed <= maxPlausibleSpeedMps) {
            dopplerSamples.addLast(DopplerSample(fix.timestampMs, speed))
        }
    }

    private fun evictExpired(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (segments.isNotEmpty() && segments.first().timestampMs < cutoff) {
            segments.removeFirst()
        }
        val dopplerCutoff = nowMs - dopplerWindowMs
        while (dopplerSamples.isNotEmpty() && dopplerSamples.first().timestampMs < dopplerCutoff) {
            dopplerSamples.removeFirst()
        }
    }
}

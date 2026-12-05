package dev.paceguard.shared.engine

import java.util.ArrayDeque

data class GpsFix(
    val lat: Double,
    val lon: Double,
    val accuracyMeters: Float,
    val timestampMs: Long
)

data class PaceSnapshot(
    val smoothedPaceSecPerKm: Int?,
    val smoothedSpeedMps: Double,
    val cumulativeDistanceMeters: Double,
    val acceptedFixes: Int,
    val rejectedFixes: Int
)

/**
 * Rolling-window GPS pace smoother with accuracy and teleport-spike rejection.
 */
class GpsPaceSmoother(
    private val windowMs: Long = 15_000L,
    private val maxAccuracyMeters: Float = 15f,
    private val maxPlausibleSpeedMps: Double = 7.5,
    private val minMovingSpeedMps: Double = 0.5
) {
    private data class Segment(
        val timestampMs: Long,
        val distanceMeters: Double,
        val deltaMs: Long
    )

    private val segments = ArrayDeque<Segment>()
    private var lastAcceptedFix: GpsFix? = null
    private var cumulativeDistanceMeters = 0.0
    private var acceptedFixes = 0
    private var rejectedFixes = 0

    fun onFix(fix: GpsFix): PaceSnapshot {
        if (fix.accuracyMeters <= 0f || fix.accuracyMeters > maxAccuracyMeters) {
            rejectedFixes++
            evictExpired(fix.timestampMs)
            return currentSnapshot()
        }

        val prev = lastAcceptedFix
        if (prev == null) {
            lastAcceptedFix = fix
            acceptedFixes++
            return currentSnapshot()
        }

        val deltaMs = fix.timestampMs - prev.timestampMs
        if (deltaMs <= 0L) {
            rejectedFixes++
            return currentSnapshot()
        }

        val segmentDist = RunningAnalyticsMath.haversineMeters(
            prev.lat, prev.lon, fix.lat, fix.lon
        )
        val segmentSpeedMps = segmentDist / (deltaMs / 1000.0)

        if (segmentSpeedMps > maxPlausibleSpeedMps) {
            // Teleport spike: discard without moving anchor
            rejectedFixes++
            evictExpired(fix.timestampMs)
            return currentSnapshot()
        }

        lastAcceptedFix = fix
        acceptedFixes++
        cumulativeDistanceMeters += segmentDist
        segments.addLast(Segment(fix.timestampMs, segmentDist, deltaMs))
        evictExpired(fix.timestampMs)
        return currentSnapshot()
    }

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
        val speedMps = if (totalDeltaMs > 0L) totalDist / (totalDeltaMs / 1000.0) else 0.0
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
            rejectedFixes = rejectedFixes
        )
    }

    fun reset() {
        segments.clear()
        lastAcceptedFix = null
        cumulativeDistanceMeters = 0.0
        acceptedFixes = 0
        rejectedFixes = 0
    }

    private fun evictExpired(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (segments.isNotEmpty() && segments.first().timestampMs < cutoff) {
            segments.removeFirst()
        }
    }
}

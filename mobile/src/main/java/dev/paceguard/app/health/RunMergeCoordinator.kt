package dev.paceguard.app.health

import dev.paceguard.shared.model.SidecarSessionLog
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Matches a SidecarSessionLog recorded on the watch with an ExerciseSessionRecord ingested
 * from Health Connect (e.g., via OHealth / Strava / Fitbit) by time overlap >= 50%
 * or start timestamp within +/- 5 minutes.
 */
object RunMergeCoordinator {

    private const val START_TOLERANCE_MS = 5 * 60 * 1000L
    private const val MIN_OVERLAP_RATIO = 0.50

    fun isMatch(
        hcStartEpochMs: Long,
        hcEndEpochMs: Long,
        sidecar: SidecarSessionLog
    ): Boolean {
        val sidecarStart = sidecar.startEpochMs
        val sidecarEnd = sidecar.endEpochMs.coerceAtLeast(sidecarStart + 1_000L)
        val hcEnd = hcEndEpochMs.coerceAtLeast(hcStartEpochMs + 1_000L)

        val overlapStart = max(hcStartEpochMs, sidecarStart)
        val overlapEnd = min(hcEnd, sidecarEnd)
        val overlapMs = (overlapEnd - overlapStart).coerceAtLeast(0L)

        val shortestDurationMs = min(hcEnd - hcStartEpochMs, sidecarEnd - sidecarStart).coerceAtLeast(1L)
        val overlapRatio = overlapMs.toDouble() / shortestDurationMs.toDouble()

        if (overlapRatio >= MIN_OVERLAP_RATIO) return true
        return abs(hcStartEpochMs - sidecarStart) <= START_TOLERANCE_MS && overlapMs > 0L
    }

    fun findBestMatch(
        hcStartEpochMs: Long,
        hcEndEpochMs: Long,
        candidates: List<SidecarSessionLog>
    ): SidecarSessionLog? {
        return candidates
            .filter { isMatch(hcStartEpochMs, hcEndEpochMs, it) }
            .minByOrNull { abs(hcStartEpochMs - it.startEpochMs) }
    }
}

package dev.paceguard.app.health

import kotlin.math.max
import kotlin.math.min

data class DailyDistanceSample(
    val packageName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val distanceMeters: Double
)

/**
 * Deduplicates Health Connect daily DistanceRecord entries within and across data origins
 * so profile/widget daily totals never double-count overlapping intervals, cumulative daily
 * snapshots, or redundant fitness tracker origins.
 */
object DailyHealthDeduplicator {

    const val PACEGUARD_PACKAGE = "dev.paceguard.app"

    private const val MIN_MEANINGFUL_OVERLAP_MS = 5_000L
    private const val MIN_MEANINGFUL_OVERLAP_RATIO = 0.25
    private const val MIN_MIDNIGHT_CROSS_OVERLAP_MS = 1_000L
    private const val NEAR_FULL_DAY_MS = 23L * 3_600_000L
    private const val MAX_YESTERDAY_BLEED_RATIO = 0.15

    private data class NormalizedInterval(
        val startMs: Long,
        val endMs: Long,
        val distanceMeters: Double
    )

    private data class IntervalLayer(
        val intervals: MutableList<NormalizedInterval>,
        var maxEndMs: Long,
        var sumMeters: Double
    )

    private data class OriginSummary(
        val packageName: String,
        val priority: Int,
        val dedupedMeters: Double,
        val intervals: List<NormalizedInterval>
    )

    fun dailyTrackerPriority(packageName: String): Int {
        val pkg = packageName.lowercase()
        return when {
            pkg.contains("heytap.health") ||
                pkg.contains("oneplus.health") ||
                pkg.contains("oplus.health") ||
                pkg.contains("shealth") ||
                pkg.contains("garmin") ||
                pkg.contains("coros") ||
                pkg.contains("suunto") ||
                pkg.contains("polar") ||
                pkg.contains("fitbit") ||
                pkg.contains("zepp") ||
                pkg.contains("huami") ||
                pkg.contains("huawei.health") -> 100
            pkg.contains("google.android.apps.fitness") ||
                pkg.contains("healthsync") -> 60
            pkg == PACEGUARD_PACKAGE ||
                pkg.contains("strava") ||
                pkg.contains("nike") ||
                pkg.contains("runkeeper") ||
                pkg.contains("adidas") ||
                pkg.contains("runtastic") ||
                pkg.contains("mapmyrun") ||
                pkg.contains("alltrails") -> 30
            else -> 50
        }
    }

    fun computeDailyDistanceMeters(
        samples: List<DailyDistanceSample>,
        windowStartMs: Long,
        windowEndMs: Long
    ): Double? {
        if (windowEndMs <= windowStartMs || samples.isEmpty()) return null

        val normalizedByOrigin = linkedMapOf<String, MutableList<NormalizedInterval>>()
        for (sample in samples) {
            val normalized = normalizeToWindow(sample, windowStartMs, windowEndMs) ?: continue
            normalizedByOrigin
                .getOrPut(sample.packageName) { mutableListOf() }
                .add(normalized)
        }
        if (normalizedByOrigin.isEmpty()) return null

        val summaries = normalizedByOrigin.mapNotNull { (pkg, intervals) ->
            val deduped = deduplicateOrigin(intervals)
            if (deduped > 0.0) {
                OriginSummary(
                    packageName = pkg,
                    priority = dailyTrackerPriority(pkg),
                    dedupedMeters = deduped,
                    intervals = intervals
                )
            } else {
                null
            }
        }
        if (summaries.isEmpty()) return null

        val primary = summaries.maxWithOrNull(
            compareBy<OriginSummary> { it.priority }.thenBy { it.dedupedMeters }
        ) ?: return null

        var totalMeters = primary.dedupedMeters

        if (primary.packageName != PACEGUARD_PACKAGE) {
            val pgSummary = summaries.firstOrNull { it.packageName == PACEGUARD_PACKAGE }
            if (pgSummary != null) {
                val disjointPg = pgSummary.intervals.filter { pgInterval ->
                    primary.intervals.none { primaryInterval ->
                        meaningfullyOverlaps(pgInterval, primaryInterval)
                    }
                }
                if (disjointPg.isNotEmpty()) {
                    totalMeters += deduplicateOrigin(disjointPg)
                }
            }
        }

        return totalMeters
    }

    private fun normalizeToWindow(
        sample: DailyDistanceSample,
        windowStartMs: Long,
        windowEndMs: Long
    ): NormalizedInterval? {
        if (!sample.distanceMeters.isFinite() || sample.distanceMeters <= 0.0) return null
        if (sample.endEpochMs <= windowStartMs || sample.startEpochMs >= windowEndMs) return null

        if (sample.endEpochMs <= sample.startEpochMs) {
            // Instantaneous point record inside [windowStartMs, windowEndMs)
            return NormalizedInterval(
                startMs = sample.startEpochMs,
                endMs = sample.startEpochMs + 1L,
                distanceMeters = sample.distanceMeters
            )
        }

        val durationMs = sample.endEpochMs - sample.startEpochMs
        val clampedStart = max(sample.startEpochMs, windowStartMs)
        val clampedEnd = min(sample.endEpochMs, windowEndMs)
        val overlapMs = clampedEnd - clampedStart
        if (overlapMs <= 0L) return null

        if (sample.startEpochMs < windowStartMs) {
            if (overlapMs < MIN_MIDNIGHT_CROSS_OVERLAP_MS) return null
            if (durationMs >= NEAR_FULL_DAY_MS &&
                (overlapMs.toDouble() / durationMs.toDouble()) <= MAX_YESTERDAY_BLEED_RATIO
            ) {
                return null
            }
        }

        val wasClipped = clampedStart > sample.startEpochMs || clampedEnd < sample.endEpochMs
        val scaledDistance = if (wasClipped) {
            sample.distanceMeters * (overlapMs.toDouble() / durationMs.toDouble())
        } else {
            sample.distanceMeters
        }
        if (!scaledDistance.isFinite() || scaledDistance <= 0.0) return null

        return NormalizedInterval(
            startMs = clampedStart,
            endMs = clampedEnd,
            distanceMeters = scaledDistance
        )
    }

    private fun meaningfullyOverlaps(a: NormalizedInterval, b: NormalizedInterval): Boolean {
        val overlapMs = min(a.endMs, b.endMs) - max(a.startMs, b.startMs)
        if (overlapMs <= 0L) return false
        val shorterMs = min(a.endMs - a.startMs, b.endMs - b.startMs).coerceAtLeast(1L)
        return overlapMs > MIN_MEANINGFUL_OVERLAP_MS ||
            (overlapMs.toDouble() / shorterMs.toDouble()) >= MIN_MEANINGFUL_OVERLAP_RATIO
    }

    private fun deduplicateOrigin(intervals: List<NormalizedInterval>): Double {
        if (intervals.isEmpty()) return 0.0
        val sorted = intervals.sortedWith(
            compareBy<NormalizedInterval> { it.startMs }.thenByDescending { it.endMs }
        )

        val components = mutableListOf<MutableList<NormalizedInterval>>()
        for (iv in sorted) {
            val matchingIndices = mutableListOf<Int>()
            for (i in components.indices) {
                if (components[i].any { existing -> meaningfullyOverlaps(existing, iv) }) {
                    matchingIndices.add(i)
                }
            }
            if (matchingIndices.isEmpty()) {
                components.add(mutableListOf(iv))
            } else {
                val baseIdx = matchingIndices[0]
                val base = components[baseIdx]
                base.add(iv)
                for (k in matchingIndices.size - 1 downTo 1) {
                    val mergeIdx = matchingIndices[k]
                    base.addAll(components[mergeIdx])
                    components.removeAt(mergeIdx)
                }
            }
        }

        var originTotal = 0.0
        for (component in components) {
            val compSorted = component.sortedWith(
                compareBy<NormalizedInterval> { it.startMs }.thenByDescending { it.endMs }
            )
            val layers = mutableListOf<IntervalLayer>()
            for (iv in compSorted) {
                val bestLayer = layers
                    .filter { layer -> layer.intervals.none { meaningfullyOverlaps(it, iv) } }
                    .maxByOrNull { it.maxEndMs }
                if (bestLayer != null) {
                    bestLayer.intervals.add(iv)
                    bestLayer.maxEndMs = max(bestLayer.maxEndMs, iv.endMs)
                    bestLayer.sumMeters += iv.distanceMeters
                } else {
                    layers.add(
                        IntervalLayer(
                            intervals = mutableListOf(iv),
                            maxEndMs = iv.endMs,
                            sumMeters = iv.distanceMeters
                        )
                    )
                }
            }
            originTotal += layers.maxOf { it.sumMeters }
        }

        return originTotal
    }
}

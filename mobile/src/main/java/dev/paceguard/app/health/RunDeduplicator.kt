package dev.paceguard.app.health

import dev.paceguard.app.data.local.RunSessionEntity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class DedupResult(
    val canonicalRuns: List<RunSessionEntity>,
    val idsToDelete: List<String>
)

/**
 * Deduplicates ExerciseSessionRecord entries written by multiple Health Connect apps
 * (e.g., OHealth + Strava + Google Fit) for the same physical run without summing metrics across apps.
 */
object RunDeduplicator {

    private const val MIN_OVERLAP_RATIO = 0.60
    private const val START_TOLERANCE_MS = 3 * 60 * 1000L
    private const val END_TOLERANCE_MS = 5 * 60 * 1000L

    fun sourcePriority(packageName: String): Int {
        val pkg = packageName.lowercase()
        return when {
            pkg == "dev.paceguard.app" -> 100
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
                pkg.contains("huawei.health") -> 90
            pkg.contains("strava") ||
                pkg.contains("nike") ||
                pkg.contains("runkeeper") ||
                pkg.contains("adidas") ||
                pkg.contains("runtastic") ||
                pkg.contains("mapmyrun") ||
                pkg.contains("alltrails") -> 50
            pkg.contains("healthsync") ||
                pkg.contains("google.android.apps.fitness") ||
                pkg.contains("healthconnect") -> 30
            else -> 20
        }
    }

    fun allLinkedHcIds(entity: RunSessionEntity): Set<String> {
        val ids = linkedSetOf<String>()
        entity.healthConnectId?.takeIf { it.isNotBlank() }?.let { ids += it }
        entity.linkedHcIdsCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .forEach { ids += it }
        return ids
    }

    fun isSamePhysicalRun(a: RunSessionEntity, b: RunSessionEntity): Boolean {
        val idsA = allLinkedHcIds(a)
        val idsB = allLinkedHcIds(b)
        if (idsA.isNotEmpty() && idsA.any { it in idsB }) return true

        val startA = a.startEpochMs
        val endA = a.endEpochMs.coerceAtLeast(startA + 1_000L)
        val startB = b.startEpochMs
        val endB = b.endEpochMs.coerceAtLeast(startB + 1_000L)

        val overlapStart = max(startA, startB)
        val overlapEnd = min(endA, endB)
        val overlapMs = (overlapEnd - overlapStart).coerceAtLeast(0L)
        if (overlapMs <= 0L) return false

        val shortestDur = min(endA - startA, endB - startB).coerceAtLeast(1L)
        val overlapRatio = overlapMs.toDouble() / shortestDur.toDouble()
        if (overlapRatio >= MIN_OVERLAP_RATIO) return true

        return abs(startA - startB) <= START_TOLERANCE_MS &&
            abs(endA - endB) <= END_TOLERANCE_MS
    }

    fun mergeDuplicates(existing: RunSessionEntity, incoming: RunSessionEntity): RunSessionEntity {
        val existingScore = qualityScore(existing)
        val incomingScore = qualityScore(incoming)

        val primary = if (incomingScore >= existingScore) incoming else existing
        val secondary = if (primary === incoming) existing else incoming

        val mergedHcIds = (allLinkedHcIds(existing) + allLinkedHcIds(incoming))
        val mergedTitle = when {
            primary.workoutName != "Outdoor Run" && primary.workoutName.isNotBlank() -> primary.workoutName
            secondary.workoutName != "Outdoor Run" && secondary.workoutName.isNotBlank() -> secondary.workoutName
            else -> primary.workoutName
        }

        val mergedDistance = if (primary.distanceMeters > 0.0) primary.distanceMeters else secondary.distanceMeters
        val mergedDuration = if (primary.activeDurationSec > 0L) primary.activeDurationSec else secondary.activeDurationSec
        val mergedPace = primary.avgPaceSecPerKm ?: secondary.avgPaceSecPerKm
        val mergedAvgHr = primary.avgHrBpm ?: secondary.avgHrBpm
        val mergedMaxHr = primary.maxHrBpm ?: secondary.maxHrBpm
        val mergedCadence = primary.avgCadenceSpm ?: secondary.avgCadenceSpm
        val mergedEf = primary.efficiencyFactor ?: secondary.efficiencyFactor
        val mergedDrift = primary.cardiacDriftPct ?: secondary.cardiacDriftPct
        val mergedStride = primary.estimatedStrideMeters ?: secondary.estimatedStrideMeters

        val mergedZones = if (hasNonEmptyJsonArray(primary.zoneSlicesJson)) primary.zoneSlicesJson else secondary.zoneSlicesJson
        val mergedHrSeries = if (hasNonEmptyJsonArray(primary.hrSeriesJson)) primary.hrSeriesJson else secondary.hrSeriesJson
        val mergedSpeedSeries = if (hasNonEmptyJsonArray(primary.speedSeriesJson)) primary.speedSeriesJson else secondary.speedSeriesJson
        val mergedSplits = if (hasNonEmptyJsonArray(primary.splitsJson)) primary.splitsJson else secondary.splitsJson
        val mergedAlerts = if (hasNonEmptyJsonArray(primary.alertsJson)) primary.alertsJson else secondary.alertsJson

        // Preserve user-entered subjective metadata & Sidecar linkage from whichever record holds it
        val mergedPain = existing.painTagsCsv.ifBlank { incoming.painTagsCsv }
        val mergedRpe = existing.rpe ?: incoming.rpe
        val mergedFootwear = existing.footwearId ?: incoming.footwearId
        val mergedNotes = existing.notes.ifBlank { incoming.notes }
        val mergedSidecarId = existing.sidecarSessionId ?: incoming.sidecarSessionId

        return primary.copy(
            id = existing.id, // preserve stable Room primary key
            healthConnectId = primary.healthConnectId ?: secondary.healthConnectId,
            sidecarSessionId = mergedSidecarId,
            workoutName = mergedTitle,
            distanceMeters = mergedDistance,
            activeDurationSec = mergedDuration,
            avgPaceSecPerKm = mergedPace,
            avgHrBpm = mergedAvgHr,
            maxHrBpm = mergedMaxHr,
            avgCadenceSpm = mergedCadence,
            efficiencyFactor = mergedEf,
            cardiacDriftPct = mergedDrift,
            estimatedStrideMeters = mergedStride,
            zoneSlicesJson = mergedZones,
            hrSeriesJson = mergedHrSeries,
            speedSeriesJson = mergedSpeedSeries,
            splitsJson = mergedSplits,
            alertsJson = mergedAlerts,
            painTagsCsv = mergedPain,
            rpe = mergedRpe,
            footwearId = mergedFootwear,
            notes = mergedNotes,
            isSyncedToHealthConnect = existing.isSyncedToHealthConnect || incoming.isSyncedToHealthConnect,
            linkedHcIdsCsv = mergedHcIds.joinToString(",")
        )
    }

    fun deduplicateList(runs: List<RunSessionEntity>): DedupResult {
        if (runs.size <= 1) return DedupResult(runs, emptyList())
        val canonical = mutableListOf<RunSessionEntity>()
        val idsToDelete = mutableListOf<String>()

        for (run in runs.sortedByDescending { it.startEpochMs }) {
            val matchIndex = canonical.indexOfFirst { isSamePhysicalRun(it, run) }
            if (matchIndex >= 0) {
                val existing = canonical[matchIndex]
                val merged = mergeDuplicates(existing, run)
                if (merged.id != run.id) {
                    idsToDelete += run.id
                }
                canonical[matchIndex] = merged
            } else {
                canonical += run
            }
        }
        return DedupResult(canonical, idsToDelete)
    }

    private fun qualityScore(run: RunSessionEntity): Int {
        val pkgScore = sourcePriority(run.sourcePackage.ifBlank { inferPackageFromLabel(run.sourceAppLabel) }) * 1000
        var richness = 0
        if (run.distanceMeters > 0.0) richness += 20
        if (run.avgHrBpm != null) richness += 15
        if (hasNonEmptyJsonArray(run.hrSeriesJson)) richness += 10
        if (hasNonEmptyJsonArray(run.speedSeriesJson)) richness += 10
        if (run.avgCadenceSpm != null) richness += 10
        if (hasNonEmptyJsonArray(run.splitsJson)) richness += 5
        if (run.activeDurationSec > 0L) richness += 5
        return pkgScore + richness
    }

    private fun inferPackageFromLabel(label: String): String = when {
        label.contains("PaceGuard", ignoreCase = true) -> "dev.paceguard.app"
        label.contains("OHealth", ignoreCase = true) -> "com.heytap.health"
        label.contains("Garmin", ignoreCase = true) -> "com.garmin.android.apps.connectmobile"
        label.contains("Coros", ignoreCase = true) -> "com.coros"
        label.contains("Samsung", ignoreCase = true) -> "com.sec.android.app.shealth"
        label.contains("Fitbit", ignoreCase = true) -> "com.fitbit.FitbitMobile"
        label.contains("Strava", ignoreCase = true) -> "com.strava"
        label.contains("Google Fit", ignoreCase = true) -> "com.google.android.apps.fitness"
        label.contains("Health Sync", ignoreCase = true) -> "nl.appyhapps.healthsync"
        else -> ""
    }

    private fun hasNonEmptyJsonArray(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.length > 2 && trimmed.startsWith("[") && trimmed != "[]"
    }
}

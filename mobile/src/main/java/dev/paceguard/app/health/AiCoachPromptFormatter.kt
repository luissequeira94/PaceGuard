package dev.paceguard.app.health

import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.ZoneTimeSlice
import dev.paceguard.shared.model.AlertEventLog
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.FootwearItem
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.SplitRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class RunTelemetryForExport(
    val runId: String,
    val sourceAppLabel: String,
    val runMode: String,
    val workoutName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val activeDurationSec: Long = 0L,
    val distanceMeters: Double,
    val avgPaceSecPerKm: Int?,
    val avgHrBpm: Int?,
    val maxHrBpm: Int?,
    val avgCadenceSpm: Int?,
    val efficiencyFactor: Double?,
    val cardiacDriftPct: Double?,
    val estimatedStrideMeters: Double?,
    val zoneSlices: List<ZoneTimeSlice>,
    val splits: List<SplitRecord>,
    val alerts: List<AlertEventLog>,
    val painTags: List<String>,
    val rpe: Int?,
    val notes: String
)

@Serializable
private data class ExportJsonSummary(
    val workoutName: String,
    val source: String,
    val mode: String,
    val durationSec: Long,
    val distanceKm: Double,
    val avgPace: String,
    val avgHrBpm: Int?,
    val maxHrBpm: Int?,
    val avgCadenceSpm: Int?,
    val efficiencyFactor: Double?,
    val cardiacDriftPct: Double?,
    val estimatedStrideMeters: Double?,
    val overstridingFlag: Boolean,
    val zonePercentages: Map<String, Float>,
    val splitCount: Int,
    val alertCount: Int,
    val rpe: Int?,
    val painTags: List<String>,
    val footwear: String?
)

object AiCoachPromptFormatter {

    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun formatPrompt(
        athlete: AthleteProfile,
        zones: HeartRateZones,
        footwear: FootwearItem?,
        run: RunTelemetryForExport
    ): String {
        val durationSec = if (run.activeDurationSec > 0L) {
            run.activeDurationSec
        } else {
            ((run.endEpochMs - run.startEpochMs) / 1000L).coerceAtLeast(0L)
        }
        val distanceKm = run.distanceMeters / 1000.0
        val overstriding = RunningAnalyticsMath.isOverstriding(
            run.estimatedStrideMeters,
            athlete.strideLengthCeilingMeters
        )
        val dateStr = DateTimeFormatter.ISO_LOCAL_DATE_TIME
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(run.startEpochMs))

        val summaryObj = ExportJsonSummary(
            workoutName = run.workoutName,
            source = run.sourceAppLabel,
            mode = run.runMode,
            durationSec = durationSec,
            distanceKm = (distanceKm * 100.0).toInt() / 100.0,
            avgPace = RunningAnalyticsMath.formatPace(run.avgPaceSecPerKm),
            avgHrBpm = run.avgHrBpm,
            maxHrBpm = run.maxHrBpm,
            avgCadenceSpm = run.avgCadenceSpm,
            efficiencyFactor = run.efficiencyFactor?.let { (it * 100.0).toInt() / 100.0 },
            cardiacDriftPct = run.cardiacDriftPct?.let { (it * 10.0).toInt() / 10.0 },
            estimatedStrideMeters = run.estimatedStrideMeters?.let { (it * 100.0).toInt() / 100.0 },
            overstridingFlag = overstriding,
            zonePercentages = run.zoneSlices.associate { "Z${it.zone}" to ((it.percentage * 10f).toInt() / 10f) },
            splitCount = run.splits.size,
            alertCount = run.alerts.size,
            rpe = run.rpe,
            painTags = run.painTags,
            footwear = footwear?.modelName
        )

        return buildString {
            appendLine("# PaceGuard Post-Run Coaching Telemetry")
            appendLine()
            appendLine("## 1. Athlete Context")
            appendLine("- **Primary Goal:** ${athlete.primaryGoal.ifBlank { "General Endurance" }}")
            appendLine("- **Profile:** Age ${athlete.age}, ${athlete.heightCm} cm, ${"%.1f".format(athlete.weightKg)} kg (${athlete.weightSource})")
            appendLine("- **HR Baselines:** Resting ${athlete.restingHr} bpm (${athlete.restingHrSource}), Max ${athlete.maxHr} bpm${athlete.lthrBpm?.let { ", LTHR $it bpm" } ?: ""}")
            appendLine("- **Calibrated HR Zones (${if (zones.isManualOverride) "Manual" else "Karvonen HRR"}):**")
            zones.asList().forEach { z ->
                appendLine("  - Z${z.zone} ${z.label}: ${z.minBpm}–${z.maxBpm} bpm")
            }
            appendLine("- **Biomechanics Guardrails:** Cadence Floor ${athlete.targetCadenceFloorSpm} spm, Stride Ceiling ${"%.2f".format(athlete.strideLengthCeilingMeters)} m")
            if (athlete.footstrikeNotes.isNotBlank()) appendLine("- **Footstrike Notes:** ${athlete.footstrikeNotes}")
            if (athlete.injuryNotes.isNotBlank()) appendLine("- **Injury/Tendon Notes:** ${athlete.injuryNotes}")
            if (footwear != null) {
                appendLine("- **Footwear:** ${footwear.modelName} (${footwear.stackHeightMm}mm stack / ${footwear.heelDropMm}mm drop / ${footwear.torsionalFeel} / ${"%.1f".format(footwear.totalKm)} km total)")
            }
            appendLine()
            appendLine("## 2. Session Telemetry ($dateStr)")
            appendLine("- **Workout:** ${run.workoutName} (${run.runMode} | ${run.sourceAppLabel})")
            appendLine("- **Distance & Duration:** ${"%.2f".format(distanceKm)} km in ${RunningAnalyticsMath.formatDuration(durationSec)}")
            appendLine("- **Pace & HR:** Avg Pace ${RunningAnalyticsMath.formatPace(run.avgPaceSecPerKm)} /km | Avg HR ${run.avgHrBpm ?: "--"} bpm | Max HR ${run.maxHrBpm ?: "--"} bpm")
            appendLine("- **Aerobic Efficiency:** EF ${run.efficiencyFactor?.let { "%.2f".format(it) } ?: "--"} | Cardiac Drift ${run.cardiacDriftPct?.let { "%+.1f%%".format(it) } ?: "--"}")
            appendLine("- **Cadence & Stride:** ${run.avgCadenceSpm ?: "--"} spm | Est. Stride ${run.estimatedStrideMeters?.let { "%.2f m".format(it) } ?: "--"}${if (overstriding) " [OVERSTRIDE FLAG]" else ""}")
            appendLine()
            appendLine("### HR Zone Distribution")
            run.zoneSlices.forEach { s ->
                appendLine("- Z${s.zone} ${s.label}: ${RunningAnalyticsMath.formatDuration(s.durationSec)} (${"%.1f".format(s.percentage)}%)")
            }
            if (run.splits.isNotEmpty()) {
                appendLine()
                appendLine("### Structured Splits")
                run.splits.forEach { sp ->
                    val dur = ((sp.endEpochMs - sp.startEpochMs) / 1000L).coerceAtLeast(0L)
                    appendLine("- #${sp.blockIndex + 1} ${sp.blockLabel} (${sp.blockType}): ${"%.0f".format(sp.distanceMeters)} m in ${RunningAnalyticsMath.formatDuration(dur)} | Pace ${RunningAnalyticsMath.formatPace(sp.avgPaceSecPerKm)} | HR ${sp.avgHrBpm ?: "--"} bpm | Alerts ${sp.alertCount}")
                }
            }
            if (run.alerts.isNotEmpty()) {
                appendLine()
                appendLine("### Live Guardrail Alerts (${run.alerts.size})")
                run.alerts.take(15).forEach { a ->
                    appendLine("- [${a.type}] ${a.message}")
                }
            }
            appendLine()
            appendLine("## 3. Subjective Feedback")
            appendLine("- **RPE (1–10):** ${run.rpe ?: "Not logged"}")
            appendLine("- **Soreness / Pain Areas:** ${if (run.painTags.isEmpty()) "NONE" else run.painTags.joinToString(", ")}")
            if (run.notes.isNotBlank()) appendLine("- **Notes:** ${run.notes}")
            appendLine()
            appendLine("## 4. Machine Summary JSON")
            appendLine("```json")
            appendLine(json.encodeToString(summaryObj))
            appendLine("```")
            appendLine()
            appendLine("Analyze aerobic efficiency, cardiac drift, zone adherence, stride mechanics, and suggest concrete adjustments for the next session.")
        }
    }
}

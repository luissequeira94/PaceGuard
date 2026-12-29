package dev.paceguard.shared.engine

import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AlertType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.IntervalBlock

data class AlertSignal(
    val type: AlertType,
    val voiceText: String,
    val shortBanner: String,
    val timestampMs: Long
)

/**
 * Evaluates live physiological/pacing telemetry with continuous-breach hysteresis,
 * per-metric cooldowns, and strict priority resolution:
 * Interval Transition > HR Ceiling Breach > Pace Too Fast > Pace Too Slow > Cadence Low.
 */
class AlertHysteresisEngine(
    private var rules: AlertRules = AlertRules()
) {
    companion object {
        const val MIN_PLAUSIBLE_RUNNING_CADENCE_SPM = 90
    }

    private val breachStartMs = mutableMapOf<AlertType, Long?>()
    private val lastFiredMs = mutableMapOf<AlertType, Long>()

    fun updateRules(newRules: AlertRules) {
        rules = newRules
    }

    fun resetBlockState(clearCooldowns: Boolean = false) {
        breachStartMs.clear()
        if (clearCooldowns) {
            lastFiredMs.clear()
        }
    }

    fun buildIntervalTransitionSignal(
        nextBlock: IntervalBlock,
        repeatLabel: String?,
        nowMs: Long
    ): AlertSignal {
        resetBlockState(clearCooldowns = false)
        val display = repeatLabel ?: nextBlock.label
        val cueSuffix = nextBlock.breathingCue?.let { ". $it" } ?: ""
        val hrSuffix = nextBlock.hrCeilingBpm?.let { ". Keep heart rate under $it" } ?: ""
        return AlertSignal(
            type = AlertType.INTERVAL_TRANSITION,
            voiceText = "$display$hrSuffix$cueSuffix",
            shortBanner = display.uppercase(),
            timestampMs = nowMs
        )
    }

    fun evaluate(
        nowMs: Long,
        block: IntervalBlock,
        zones: HeartRateZones,
        currentHrBpm: Int?,
        smoothedPaceSecPerKm: Int?,
        cadenceSpm: Int?,
        fallbackCadenceFloorSpm: Int?,
        unit: DistanceUnit = DistanceUnit.KM
    ): AlertSignal? {
        val breachDurationMs = rules.breachDurationSec.coerceAtLeast(1) * 1000L
        val cooldownMs = rules.cooldownSec.coerceAtLeast(1) * 1000L

        val hrCeiling = block.hrCeilingBpm
            ?: block.targetZone?.let { HeartRateZoneCalculator.hrCeilingForZone(it, zones) }

        val hrBreached = hrCeiling != null && currentHrBpm != null && currentHrBpm > hrCeiling
        val paceFast = block.paceWindow != null && smoothedPaceSecPerKm != null &&
            smoothedPaceSecPerKm < block.paceWindow.minSecPerKm
        val paceSlow = block.paceWindow != null && smoothedPaceSecPerKm != null &&
            smoothedPaceSecPerKm > block.paceWindow.maxSecPerKm

        val cadenceFloor = block.cadenceFloorSpm ?: fallbackCadenceFloorSpm
        val cadenceLow = cadenceFloor != null && cadenceSpm != null &&
            cadenceSpm in MIN_PLAUSIBLE_RUNNING_CADENCE_SPM until cadenceFloor

        val candidates = mutableListOf<AlertSignal>()

        if (checkHysteresis(AlertType.HR_CEILING_BREACH, hrBreached, nowMs, breachDurationMs, cooldownMs)) {
            candidates += AlertSignal(
                type = AlertType.HR_CEILING_BREACH,
                voiceText = "Easy. Heart rate $currentHrBpm, over cap $hrCeiling.",
                shortBanner = "HR $currentHrBpm > CAP $hrCeiling",
                timestampMs = nowMs
            )
        }

        if (checkHysteresis(AlertType.PACE_TOO_FAST, paceFast, nowMs, breachDurationMs, cooldownMs)) {
            val speechPace = RunningAnalyticsMath.formatPaceForSpeech(smoothedPaceSecPerKm, unit)
            val voice = if (speechPace.isNotEmpty()) "Slow down. Pace $speechPace." else "Slow down."
            candidates += AlertSignal(
                type = AlertType.PACE_TOO_FAST,
                voiceText = voice,
                shortBanner = "PACE FAST — BRAKE",
                timestampMs = nowMs
            )
        }

        if (checkHysteresis(AlertType.PACE_TOO_SLOW, paceSlow, nowMs, breachDurationMs, cooldownMs)) {
            val speechPace = RunningAnalyticsMath.formatPaceForSpeech(smoothedPaceSecPerKm, unit)
            val voice = if (speechPace.isNotEmpty()) "Pick it up. Pace $speechPace." else "Pick it up."
            candidates += AlertSignal(
                type = AlertType.PACE_TOO_SLOW,
                voiceText = voice,
                shortBanner = "PACE SLOW — LIFT",
                timestampMs = nowMs
            )
        }

        if (checkHysteresis(AlertType.CADENCE_LOW, cadenceLow, nowMs, breachDurationMs, cooldownMs)) {
            candidates += AlertSignal(
                type = AlertType.CADENCE_LOW,
                voiceText = "Quick steps. Cadence $cadenceSpm.",
                shortBanner = "CADENCE $cadenceSpm < $cadenceFloor",
                timestampMs = nowMs
            )
        }

        val winner = candidates.minByOrNull { it.type.priority } ?: return null
        lastFiredMs[winner.type] = nowMs
        breachStartMs[winner.type] = null
        return winner
    }

    private fun checkHysteresis(
        type: AlertType,
        isBreached: Boolean,
        nowMs: Long,
        breachDurationMs: Long,
        cooldownMs: Long
    ): Boolean {
        if (!isBreached) {
            breachStartMs[type] = null
            return false
        }
        val start = breachStartMs[type]
        if (start == null) {
            breachStartMs[type] = nowMs
            return false
        }
        if (nowMs - start < breachDurationMs) {
            return false
        }
        val lastFired = lastFiredMs[type]
        if (lastFired != null && (nowMs - lastFired) < cooldownMs) {
            return false
        }
        return true
    }
}

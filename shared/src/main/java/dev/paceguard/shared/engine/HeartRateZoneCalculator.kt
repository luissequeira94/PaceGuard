package dev.paceguard.shared.engine

import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.ZoneBound
import kotlin.math.roundToInt

object HeartRateZoneCalculator {

    /**
     * Computes 5 heart rate zones using Karvonen Heart Rate Reserve (HRR):
     * Target = RestingHR + pct * (MaxHR - RestingHR)
     * Z1: 50-60%, Z2: 60-70%, Z3: 70-80%, Z4: 80-90%, Z5: 90-100%.
     */
    fun calculateKarvonenZones(restingHr: Int, maxHr: Int): HeartRateZones {
        val safeRest = restingHr.coerceIn(30, 120)
        val safeMax = maxHr.coerceAtLeast(safeRest + 40)
        val hrr = safeMax - safeRest

        fun bpmAt(pct: Double): Int = (safeRest + pct * hrr).roundToInt()

        val z1Min = bpmAt(0.50)
        val z1Max = bpmAt(0.60)
        val z2Min = z1Max + 1
        val z2Max = bpmAt(0.70).coerceAtLeast(z2Min)
        val z3Min = z2Max + 1
        val z3Max = bpmAt(0.80).coerceAtLeast(z3Min)
        val z4Min = z3Max + 1
        val z4Max = bpmAt(0.90).coerceAtLeast(z4Min)
        val z5Min = z4Max + 1
        val z5Max = safeMax.coerceAtLeast(z5Min)

        return HeartRateZones(
            z1 = ZoneBound(1, "RECOVERY", z1Min, z1Max),
            z2 = ZoneBound(2, "AEROBIC BASE", z2Min, z2Max),
            z3 = ZoneBound(3, "TEMPO", z3Min, z3Max),
            z4 = ZoneBound(4, "THRESHOLD", z4Min, z4Max),
            z5 = ZoneBound(5, "ANAEROBIC", z5Min, z5Max),
            isManualOverride = false
        )
    }

    fun resolveZones(profile: AthleteProfile, existing: HeartRateZones?): HeartRateZones {
        if (existing != null && existing.isManualOverride) {
            return existing
        }
        return calculateKarvonenZones(profile.restingHr, profile.maxHr)
    }

    fun classifyZone(bpm: Int, zones: HeartRateZones): Int = when {
        bpm < zones.z1.minBpm -> 0
        bpm <= zones.z1.maxBpm -> 1
        bpm <= zones.z2.maxBpm -> 2
        bpm <= zones.z3.maxBpm -> 3
        bpm <= zones.z4.maxBpm -> 4
        else -> 5
    }

    fun hrCeilingForZone(zone: Int, zones: HeartRateZones): Int = when (zone) {
        1 -> zones.z1.maxBpm
        2 -> zones.z2.maxBpm
        3 -> zones.z3.maxBpm
        4 -> zones.z4.maxBpm
        else -> zones.z5.maxBpm
    }
}

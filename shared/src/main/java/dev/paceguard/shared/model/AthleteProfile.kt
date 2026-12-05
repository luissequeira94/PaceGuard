package dev.paceguard.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class DataSourceTag {
    MANUAL,
    HEALTH_CONNECT,
    INTERVALS_ICU
}

@Serializable
enum class DistanceUnit {
    KM,
    MI
}

@Serializable
data class ZoneBound(
    val zone: Int,
    val label: String,
    val minBpm: Int,
    val maxBpm: Int
)

@Serializable
data class HeartRateZones(
    val z1: ZoneBound,
    val z2: ZoneBound,
    val z3: ZoneBound,
    val z4: ZoneBound,
    val z5: ZoneBound,
    val isManualOverride: Boolean = false,
    val sourceLabel: String? = null
) {
    fun asList(): List<ZoneBound> = listOf(z1, z2, z3, z4, z5)

    fun boundForZone(zone: Int): ZoneBound = when (zone) {
        1 -> z1
        2 -> z2
        3 -> z3
        4 -> z4
        else -> z5
    }
}

@Serializable
data class AlertRules(
    val breachDurationSec: Int = 12,
    val cooldownSec: Int = 45,
    val voiceEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val autoPauseEnabled: Boolean = false
)

@Serializable
data class AthleteProfile(
    val age: Int = 32,
    val heightCm: Int = 175,
    val weightKg: Double = 70.0,
    val weightSource: DataSourceTag = DataSourceTag.MANUAL,
    val restingHr: Int = 56,
    val restingHrSource: DataSourceTag = DataSourceTag.MANUAL,
    val maxHr: Int = 188,
    val lthrBpm: Int? = null,
    val thresholdPaceSecPerKm: Int? = null,
    val targetCadenceFloorSpm: Int = 150,
    val strideLengthCeilingMeters: Double = 1.15,
    val footstrikeNotes: String = "",
    val injuryNotes: String = "",
    val primaryGoal: String = "Aerobic Base & Durability",
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class AthleteSyncPayload(
    val profile: AthleteProfile,
    val zones: HeartRateZones,
    val alertRules: AlertRules,
    val syncedAtEpochMs: Long
)

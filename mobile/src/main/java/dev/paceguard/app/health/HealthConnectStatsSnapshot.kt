package dev.paceguard.app.health

import kotlinx.serialization.Serializable

@Serializable
data class HealthConnectStatsSnapshot(
    val syncedAtEpochMs: Long = 0L,
    val hasAnyHealthPermission: Boolean = false,
    val todaySteps: Long? = null,
    val sevenDayAvgSteps: Long? = null,
    val todayDistanceMeters: Double? = null,
    val todayActiveKcal: Double? = null,
    val todayMinHrBpm: Int? = null,
    val todayMaxHrBpm: Int? = null,
    val lastSleepDurationMinutes: Long? = null,
    val lastSleepStartEpochMs: Long? = null,
    val lastSleepEndEpochMs: Long? = null,
    val lastSleepDeepMinutes: Long? = null,
    val lastSleepRemMinutes: Long? = null,
    val lastSleepLightMinutes: Long? = null,
    val sevenDayAvgSleepMinutes: Long? = null,
    val latestRhrBpm: Int? = null,
    val sevenDayAvgRhrBpm: Int? = null,
    val latestHrvRmssdMs: Double? = null,
    val sevenDayAvgHrvRmssdMs: Double? = null,
    val latestWeightKg: Double? = null
)

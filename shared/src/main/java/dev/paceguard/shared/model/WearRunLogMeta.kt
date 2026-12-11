package dev.paceguard.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class WearRunLogMeta(
    val sessionId: String,
    val workoutName: String,
    val runMode: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val durationSec: Long,
    val totalDistanceMeters: Double,
    val rawFixesReceived: Int,
    val acceptedFixes: Int,
    val rejectedFixes: Int,
    val avgHrBpm: Int? = null,
    val deviceModel: String = "",
    val appVersion: String = ""
)

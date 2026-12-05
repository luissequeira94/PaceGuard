package dev.paceguard.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class RunMode {
    SIDECAR,
    STANDALONE
}

@Serializable
enum class AlertType(val priority: Int) {
    INTERVAL_TRANSITION(0),
    HR_CEILING_BREACH(1),
    PACE_TOO_FAST(2),
    PACE_TOO_SLOW(3),
    CADENCE_LOW(4)
}

@Serializable
data class AlertEventLog(
    val timestampEpochMs: Long,
    val type: AlertType,
    val message: String
)

@Serializable
data class SplitRecord(
    val blockIndex: Int,
    val blockLabel: String,
    val blockType: BlockType,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val distanceMeters: Double,
    val avgPaceSecPerKm: Int? = null,
    val avgHrBpm: Int? = null,
    val avgCadenceSpm: Int? = null,
    val targetPaceWindow: PaceWindow? = null,
    val targetHrCeilingBpm: Int? = null,
    val alertCount: Int = 0
)

@Serializable
data class RoutePoint(
    val timestampEpochMs: Long,
    val lat: Double,
    val lon: Double,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float = 0f
)

@Serializable
data class HrSample(
    val timestampEpochMs: Long,
    val bpm: Int
)

@Serializable
data class SpeedSample(
    val timestampEpochMs: Long,
    val metersPerSec: Double
)

@Serializable
data class CadenceSample(
    val timestampEpochMs: Long,
    val spm: Int
)

@Serializable
data class SidecarSessionLog(
    val sessionId: String,
    val workoutId: String? = null,
    val workoutName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val totalDistanceMeters: Double,
    val avgHrBpm: Int? = null,
    val maxHrBpm: Int? = null,
    val avgCadenceSpm: Int? = null,
    val splits: List<SplitRecord> = emptyList(),
    val alerts: List<AlertEventLog> = emptyList(),
    val hrSamples: List<HrSample> = emptyList()
)

@Serializable
data class StandaloneSessionBundle(
    val sessionId: String,
    val workoutId: String? = null,
    val workoutName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val totalDistanceMeters: Double,
    val routePoints: List<RoutePoint> = emptyList(),
    val hrSamples: List<HrSample> = emptyList(),
    val speedSamples: List<SpeedSample> = emptyList(),
    val cadenceSamples: List<CadenceSample> = emptyList(),
    val splits: List<SplitRecord> = emptyList(),
    val alerts: List<AlertEventLog> = emptyList()
)

@Serializable
data class SessionUploadEnvelope(
    val mode: RunMode,
    val sidecarLog: SidecarSessionLog? = null,
    val standaloneBundle: StandaloneSessionBundle? = null
)

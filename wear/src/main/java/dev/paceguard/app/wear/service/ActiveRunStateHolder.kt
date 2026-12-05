package dev.paceguard.app.wear.service

import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.PaceWindow
import dev.paceguard.shared.model.RunMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveRunUiState(
    val isActive: Boolean = false,
    val runMode: RunMode = RunMode.SIDECAR,
    val workoutName: String = "",
    val blockLabel: String = "",
    val blockType: BlockType = BlockType.RUN,
    val nextBlockLabel: String? = null,
    val isTimedBlock: Boolean = false,
    val blockRemainingSec: Long? = null,
    val blockRemainingMeters: Double? = null,
    val blockProgressFraction: Float = 1f,
    val livePaceSecPerKm: Int? = null,
    val liveHrBpm: Int? = null,
    val currentZone: Int = 0,
    val avgHrBpm: Int? = null,
    val liveCadenceSpm: Int = 0,
    val totalDistanceMeters: Double = 0.0,
    val totalElapsedSec: Long = 0L,
    val isPaused: Boolean = false,
    val isAutoPaused: Boolean = false,
    val isVoiceMuted: Boolean = false,
    val targetPaceWindow: PaceWindow? = null,
    val targetHrCeilingBpm: Int? = null,
    val targetZone: Int? = null,
    val targetCadenceFloorSpm: Int? = null,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val hasGpsPermission: Boolean = true,
    val isGpsLocked: Boolean = false,
    val gpsAccuracyMeters: Float? = null,
    val activeAlertBanner: String? = null,
    val activeAlertZoneColor: Int = 2
)

@Singleton
class ActiveRunStateHolder @Inject constructor() {
    private val _state = MutableStateFlow(ActiveRunUiState())
    val state: StateFlow<ActiveRunUiState> = _state.asStateFlow()

    fun update(newState: ActiveRunUiState) {
        _state.value = newState
    }

    fun reset() {
        _state.value = ActiveRunUiState()
    }
}

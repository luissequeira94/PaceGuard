package dev.paceguard.app.run

import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.PaceWindow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class PhoneRunUiState(
    val isActive: Boolean = false,
    val workoutId: String? = null,
    val workoutName: String = "",
    val workoutDescription: String = "",
    val blockLabel: String = "",
    val blockType: BlockType = BlockType.RUN,
    val nextBlockLabel: String? = null,
    val currentStepNumber: Int = 1,
    val totalSteps: Int = 1,
    val isTimedBlock: Boolean = false,
    val blockRemainingSec: Long? = null,
    val blockRemainingMeters: Double? = null,
    val blockProgressFraction: Float = 1f,
    val livePaceSecPerKm: Int? = null,
    val liveCadenceSpm: Int = 0,
    val totalDistanceMeters: Double = 0.0,
    val totalElapsedSec: Long = 0L,
    val isPaused: Boolean = false,
    val isVoiceMuted: Boolean = false,
    val targetPaceWindow: PaceWindow? = null,
    val targetCadenceFloorSpm: Int? = null,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val hasGpsPermission: Boolean = true,
    val isGpsLocked: Boolean = false,
    val gpsAccuracyMeters: Float? = null,
    val activeAlertBanner: String? = null,
    val activeAlertZoneColor: Int = 2,
    val lastFinishedRunId: String? = null
)

@Singleton
class PhoneRunStateHolder @Inject constructor() {
    private val _state = MutableStateFlow(PhoneRunUiState())
    val state: StateFlow<PhoneRunUiState> = _state.asStateFlow()

    fun update(newState: PhoneRunUiState) {
        _state.value = newState
    }

    fun markFinished(runId: String) {
        _state.value = PhoneRunUiState(lastFinishedRunId = runId)
    }

    fun consumeFinishedRunId() {
        _state.value = _state.value.copy(lastFinishedRunId = null)
    }

    fun reset() {
        val finishedId = _state.value.lastFinishedRunId
        _state.value = PhoneRunUiState(lastFinishedRunId = finishedId)
    }
}

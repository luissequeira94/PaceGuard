package dev.paceguard.app.wear.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.wear.data.PendingUploadDao
import dev.paceguard.app.wear.data.SyncedWorkoutDao
import dev.paceguard.app.wear.data.WearConfigDao
import dev.paceguard.app.wear.data.WearConfigEntity
import dev.paceguard.app.wear.service.ActiveRunStateHolder
import dev.paceguard.app.wear.service.ActiveRunUiState
import dev.paceguard.app.wear.service.PaceGuardRunService
import dev.paceguard.app.wear.sync.WearSessionUploader
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.RunMode
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

@HiltViewModel
class WearViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val syncedWorkoutDao: SyncedWorkoutDao,
    private val wearConfigDao: WearConfigDao,
    pendingUploadDao: PendingUploadDao,
    private val stateHolder: ActiveRunStateHolder,
    private val sessionUploader: WearSessionUploader,
    private val json: Json
) : ViewModel() {

    val activeRunState: StateFlow<ActiveRunUiState> = stateHolder.state

    val workouts: StateFlow<List<WorkoutPlan>> = syncedWorkoutDao.observeAll()
        .map { entities ->
            val parsed = entities.mapNotNull { e ->
                runCatching { json.decodeFromString<WorkoutPlan>(e.planJson) }.getOrNull()
            }
            parsed.ifEmpty { StarterWorkouts.defaultTemplates() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StarterWorkouts.defaultTemplates())

    val selectedMode: StateFlow<RunMode> = wearConfigDao.observe()
        .map { cfg ->
            cfg?.selectedRunMode?.let {
                runCatching { RunMode.valueOf(it) }.getOrDefault(RunMode.SIDECAR)
            } ?: RunMode.SIDECAR
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RunMode.SIDECAR)

    val pendingUploadsCount: StateFlow<Int> = pendingUploadDao.observePendingCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    init {
        viewModelScope.launch {
            sessionUploader.retryPendingUploads()
        }
    }

    fun toggleRunMode() {
        viewModelScope.launch {
            val next = if (selectedMode.value == RunMode.SIDECAR) RunMode.STANDALONE else RunMode.SIDECAR
            val existing = wearConfigDao.get()
            if (existing != null) {
                wearConfigDao.upsert(existing.copy(selectedRunMode = next.name))
            } else {
                val p = AthleteProfile()
                val z = HeartRateZoneCalculator.calculateKarvonenZones(p.restingHr, p.maxHr)
                wearConfigDao.upsert(
                    WearConfigEntity(
                        id = 1,
                        profileJson = json.encodeToString(p),
                        zonesJson = json.encodeToString(z),
                        alertRulesJson = json.encodeToString(AlertRules()),
                        lastSyncedEpochMs = 0L,
                        selectedRunMode = next.name
                    )
                )
            }
        }
    }

    fun startFreeHrCappedRun() {
        val intent = Intent(context, PaceGuardRunService::class.java).apply {
            action = PaceGuardRunService.ACTION_START
            putExtra(PaceGuardRunService.EXTRA_FREE_RUN, true)
            putExtra(PaceGuardRunService.EXTRA_RUN_MODE, selectedMode.value.name)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun startWorkout(workoutId: String) {
        val intent = Intent(context, PaceGuardRunService::class.java).apply {
            action = PaceGuardRunService.ACTION_START
            putExtra(PaceGuardRunService.EXTRA_WORKOUT_ID, workoutId)
            putExtra(PaceGuardRunService.EXTRA_FREE_RUN, false)
            putExtra(PaceGuardRunService.EXTRA_RUN_MODE, selectedMode.value.name)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun pauseOrResume() {
        context.startService(
            Intent(context, PaceGuardRunService::class.java).apply {
                action = PaceGuardRunService.ACTION_PAUSE_RESUME
            }
        )
    }

    fun skipBlock() {
        context.startService(
            Intent(context, PaceGuardRunService::class.java).apply {
                action = PaceGuardRunService.ACTION_SKIP_BLOCK
            }
        )
    }

    fun toggleMute() {
        context.startService(
            Intent(context, PaceGuardRunService::class.java).apply {
                action = PaceGuardRunService.ACTION_TOGGLE_MUTE
            }
        )
    }

    fun stopAndSaveRun() {
        context.startService(
            Intent(context, PaceGuardRunService::class.java).apply {
                action = PaceGuardRunService.ACTION_STOP_AND_SAVE
            }
        )
    }

    fun retryUploads() {
        viewModelScope.launch {
            sessionUploader.retryPendingUploads()
        }
    }
}

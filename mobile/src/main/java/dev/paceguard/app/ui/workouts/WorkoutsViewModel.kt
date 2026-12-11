package dev.paceguard.app.ui.workouts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.local.WorkoutEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.data.prefs.IntervalsIcuConfig
import dev.paceguard.app.intervals.IntervalsIcuSyncRepository
import dev.paceguard.app.wearsync.WatchSyncRepository
import dev.paceguard.app.wearsync.WatchSyncStatus
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class WorkoutsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workoutDao: WorkoutDao,
    private val prefsRepo: AthletePreferencesRepository,
    private val watchSyncRepository: WatchSyncRepository,
    private val intervalsSyncRepo: IntervalsIcuSyncRepository,
    private val json: Json
) : ViewModel() {

    val workouts: StateFlow<List<WorkoutPlan>> = workoutDao.observeAll()
        .map { entities ->
            entities.mapNotNull { entity ->
                runCatching { json.decodeFromString<WorkoutPlan>(entity.planJson) }.getOrNull()
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchStatus: StateFlow<WatchSyncStatus> = watchSyncRepository.status

    val intervalsConfig: StateFlow<IntervalsIcuConfig> = prefsRepo.intervalsIcuConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IntervalsIcuConfig())

    val distanceUnit: StateFlow<DistanceUnit> = prefsRepo.profileFlow
        .map { it.distanceUnit }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DistanceUnit.KM)

    private val _isSyncingIntervals = MutableStateFlow(false)
    val isSyncingIntervals: StateFlow<Boolean> = _isSyncingIntervals.asStateFlow()

    private val _pushMessage = MutableStateFlow<String?>(null)
    val pushMessage: StateFlow<String?> = _pushMessage.asStateFlow()

    init {
        viewModelScope.launch {
            seedStarterWorkoutsIfNeeded()
            watchSyncRepository.refreshConnection()
        }
    }

    private suspend fun seedStarterWorkoutsIfNeeded() {
        withContext(Dispatchers.IO) {
            if (!prefsRepo.hasSeededTemplates() && workoutDao.count() == 0) {
                val now = System.currentTimeMillis()
                val starters = StarterWorkouts.defaultTemplates(now).map { plan ->
                    WorkoutEntity(
                        id = plan.id,
                        name = plan.name,
                        planJson = json.encodeToString(plan),
                        updatedAtEpochMs = now,
                        isStarterTemplate = true
                    )
                }
                workoutDao.upsertAll(starters)
                prefsRepo.markSeededTemplates()
            }
        }
    }

    suspend fun loadWorkout(workoutId: String): WorkoutPlan {
        if (workoutId == "new") {
            val now = System.currentTimeMillis()
            return WorkoutPlan(
                id = UUID.randomUUID().toString(),
                name = "Custom Workout",
                description = "",
                elements = listOf(
                    IntervalBlock(
                        id = UUID.randomUUID().toString(),
                        type = BlockType.RUN,
                        label = "MAIN SET",
                        trigger = BlockTrigger.DurationTrigger(1200),
                        targetZone = 2
                    )
                ),
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        }
        val entity = workoutDao.getById(workoutId)
        return entity?.let {
            runCatching { json.decodeFromString<WorkoutPlan>(it.planJson) }.getOrNull()
        } ?: loadWorkout("new")
    }

    fun saveWorkout(plan: WorkoutPlan) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = plan.copy(
                updatedAtEpochMs = now,
                createdAtEpochMs = if (plan.createdAtEpochMs == 0L) now else plan.createdAtEpochMs
            )
            workoutDao.upsert(
                WorkoutEntity(
                    id = updated.id,
                    name = updated.name,
                    planJson = json.encodeToString(updated),
                    updatedAtEpochMs = now,
                    isStarterTemplate = false,
                    scheduledDateIso = updated.scheduledDateIso,
                    externalSource = updated.externalSource,
                    externalId = updated.externalId
                )
            )
            PaceGuardWidgetUpdater.requestRefreshAsync(context)
        }
    }

    fun deleteWorkout(id: String) {
        viewModelScope.launch {
            workoutDao.deleteById(id)
            PaceGuardWidgetUpdater.requestRefreshAsync(context)
        }
    }

    fun pushToWatch() {
        viewModelScope.launch {
            _pushMessage.value = "PUSHING..."
            val allPlans = withContext(Dispatchers.IO) {
                workoutDao.getAll().mapNotNull {
                    runCatching { json.decodeFromString<WorkoutPlan>(it.planJson) }.getOrNull()
                }
            }
            val result = watchSyncRepository.pushAllToWatch(
                profile = prefsRepo.getProfile(),
                zones = prefsRepo.getZones(),
                rules = prefsRepo.getAlertRules(),
                workouts = allPlans
            )
            _pushMessage.value = result.fold(
                onSuccess = { status ->
                    if (status.isConnected) "PUSHED TO WATCH" else "QUEUED (WATCH OFFLINE)"
                },
                onFailure = { "SYNC FAILED" }
            )
        }
    }

    fun syncIntervalsNow() {
        if (_isSyncingIntervals.value) return
        viewModelScope.launch {
            _isSyncingIntervals.value = true
            _pushMessage.value = "SYNCING INTERVALS.ICU..."
            val result = intervalsSyncRepo.syncNow()
            _pushMessage.value = result.fold(
                onSuccess = { it.summary },
                onFailure = { "INTERVALS SYNC FAILED: ${it.message ?: "ERROR"}" }
            )
            _isSyncingIntervals.value = false
        }
    }

    fun clearPushMessage() {
        _pushMessage.value = null
    }
}

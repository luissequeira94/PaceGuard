package dev.paceguard.app.ui.runs

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.FootwearDao
import dev.paceguard.app.data.local.FootwearEntity
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.AiCoachPromptFormatter
import dev.paceguard.app.health.HcAvailability
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.health.RunTelemetryForExport
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.engine.ZoneTimeSlice
import dev.paceguard.shared.model.AlertEventLog
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.FootwearItem
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.HrSample
import dev.paceguard.shared.model.SpeedSample
import dev.paceguard.shared.model.SplitRecord
import dev.paceguard.shared.model.TorsionalFeel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class RunsUiState(
    val hcAvailability: HcAvailability = HcAvailability.UNAVAILABLE,
    val grantedPermissions: Set<String> = emptySet(),
    val isSyncing: Boolean = false,
    val syncMessage: String = "READY"
)

@HiltViewModel
class RunsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val runSessionDao: RunSessionDao,
    private val footwearDao: FootwearDao,
    private val prefsRepo: AthletePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
    private val json: Json
) : ViewModel() {

    val runs: StateFlow<List<RunSessionEntity>> = runSessionDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val footwear: StateFlow<List<FootwearEntity>> = footwearDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val profile: StateFlow<AthleteProfile> = prefsRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AthleteProfile())

    val zones: StateFlow<HeartRateZones> = prefsRepo.zonesFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            dev.paceguard.shared.engine.HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
        )

    val lastHcSyncMs: StateFlow<Long> = prefsRepo.lastHcSyncMsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _uiState = MutableStateFlow(RunsUiState())
    val uiState: StateFlow<RunsUiState> = _uiState.asStateFlow()

    init {
        refreshHealthConnectStatus()
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            val availability = healthConnectManager.checkAvailability()
            val granted = healthConnectManager.getGrantedPermissions()
            _uiState.value = _uiState.value.copy(
                hcAvailability = availability,
                grantedPermissions = granted
            )
        }
    }

    fun syncNow(forceFullResync: Boolean = false) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSyncing = true,
                syncMessage = if (forceFullResync) "RE-SYNCING..." else "SYNCING..."
            )
            val summary = runCatching { healthConnectManager.syncIncremental(forceFullResync = forceFullResync) }
                .getOrElse {
                    dev.paceguard.app.health.HcSyncSummary(0, 0, "SYNC ERROR")
                }
            val granted = healthConnectManager.getGrantedPermissions()
            _uiState.value = _uiState.value.copy(
                isSyncing = false,
                grantedPermissions = granted,
                syncMessage = summary.statusMessage
            )
            PaceGuardWidgetUpdater.requestRefreshAsync(context)
        }
    }

    fun buildInstallIntent() = healthConnectManager.buildInstallOrUpdateIntent()

    fun observeRun(runId: String) = runSessionDao.observeById(runId)

    fun updateSubjectiveLog(
        run: RunSessionEntity,
        painTags: List<String>,
        rpe: Int?,
        footwearId: String?,
        notes: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val prevFootwearId = run.footwearId
            val updated = run.copy(
                painTagsCsv = painTags.joinToString(","),
                rpe = rpe,
                footwearId = footwearId,
                notes = notes
            )
            runSessionDao.upsert(updated)

            // Recompute auto-accumulated mileage for affected shoes
            listOfNotNull(prevFootwearId, footwearId).distinct().forEach { fId ->
                val shoe = footwearDao.getById(fId) ?: return@forEach
                val loggedMeters = runSessionDao.sumDistanceForFootwear(fId)
                footwearDao.upsert(shoe.copy(loggedKm = loggedMeters / 1000.0))
            }
        }
    }

    fun decodeSlices(raw: String): List<ZoneTimeSlice> =
        runCatching { json.decodeFromString<List<ZoneTimeSlice>>(raw) }.getOrDefault(emptyList())

    fun decodeHrSeries(raw: String): List<HrSample> =
        runCatching { json.decodeFromString<List<HrSample>>(raw) }.getOrDefault(emptyList())

    fun decodeSpeedSeries(raw: String): List<SpeedSample> =
        runCatching { json.decodeFromString<List<SpeedSample>>(raw) }.getOrDefault(emptyList())

    fun decodeSplits(raw: String): List<SplitRecord> =
        runCatching { json.decodeFromString<List<SplitRecord>>(raw) }.getOrDefault(emptyList())

    fun decodeAlerts(raw: String): List<AlertEventLog> =
        runCatching { json.decodeFromString<List<AlertEventLog>>(raw) }.getOrDefault(emptyList())

    fun generateCoachPrompt(run: RunSessionEntity): String {
        val selectedShoe = footwear.value.firstOrNull { it.id == run.footwearId }?.let {
            FootwearItem(
                id = it.id,
                modelName = it.modelName,
                stackHeightMm = it.stackHeightMm,
                heelDropMm = it.heelDropMm,
                torsionalFeel = runCatching { TorsionalFeel.valueOf(it.torsionalFeel) }
                    .getOrDefault(TorsionalFeel.MODERATE),
                initialKm = it.initialKm,
                loggedKm = it.loggedKm,
                isRetired = it.isRetired
            )
        }
        val exportData = RunTelemetryForExport(
            runId = run.id,
            sourceAppLabel = run.sourceAppLabel,
            runMode = run.runMode,
            workoutName = run.workoutName,
            startEpochMs = run.startEpochMs,
            endEpochMs = run.endEpochMs,
            activeDurationSec = run.activeDurationSec,
            distanceMeters = run.distanceMeters,
            avgPaceSecPerKm = run.avgPaceSecPerKm,
            avgHrBpm = run.avgHrBpm,
            maxHrBpm = run.maxHrBpm,
            avgCadenceSpm = run.avgCadenceSpm,
            efficiencyFactor = run.efficiencyFactor,
            cardiacDriftPct = run.cardiacDriftPct,
            estimatedStrideMeters = run.estimatedStrideMeters,
            zoneSlices = decodeSlices(run.zoneSlicesJson),
            splits = decodeSplits(run.splitsJson),
            alerts = decodeAlerts(run.alertsJson),
            painTags = run.painTagsCsv.split(",").filter { it.isNotBlank() },
            rpe = run.rpe,
            notes = run.notes
        )
        return AiCoachPromptFormatter.formatPrompt(
            athlete = profile.value,
            zones = zones.value,
            footwear = selectedShoe,
            run = exportData
        )
    }
}

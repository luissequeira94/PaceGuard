package dev.paceguard.app.ui.watch

import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.HcAvailability
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.wearsync.SyncedWearRunLog
import dev.paceguard.app.wearsync.WatchSyncRepository
import dev.paceguard.app.wearsync.WatchSyncStatus
import dev.paceguard.app.wearsync.WearRunLogRepository
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class MobileReadinessState(
    val hcAvailable: Boolean = false,
    val hcReadGranted: Boolean = false,
    val hcBackgroundGranted: Boolean = false,
    val hcWriteGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false
)

@HiltViewModel
class WatchHubViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val watchSyncRepository: WatchSyncRepository,
    private val wearRunLogRepository: WearRunLogRepository,
    private val workoutDao: WorkoutDao,
    private val prefsRepo: AthletePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
    private val json: Json
) : ViewModel() {

    val watchStatus: StateFlow<WatchSyncStatus> = watchSyncRepository.status

    val runLogs: StateFlow<List<SyncedWearRunLog>> = wearRunLogRepository.logs

    val distanceUnit: StateFlow<DistanceUnit> = prefsRepo.profileFlow
        .map { it.distanceUnit }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DistanceUnit.KM)

    private val _readiness = MutableStateFlow(MobileReadinessState())
    val readiness: StateFlow<MobileReadinessState> = _readiness.asStateFlow()

    private val _statusMsg = MutableStateFlow<String?>(null)
    val statusMsg: StateFlow<String?> = _statusMsg.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            watchSyncRepository.refreshConnection()
            val avail = healthConnectManager.checkAvailability() == HcAvailability.AVAILABLE
            val granted = healthConnectManager.getGrantedPermissions()
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val unrestricted = pm.isIgnoringBatteryOptimizations(context.packageName)
            _readiness.value = MobileReadinessState(
                hcAvailable = avail,
                hcReadGranted = HealthConnectManager.CORE_READ_PERMISSIONS.all { it in granted },
                hcBackgroundGranted = HealthConnectManager.BACKGROUND_READ_PERMISSION in granted,
                hcWriteGranted = HealthConnectManager.WRITE_PERMISSIONS.all { it in granted },
                batteryUnrestricted = unrestricted
            )
        }
    }

    fun pingWatch() {
        viewModelScope.launch {
            _statusMsg.value = "PINGING..."
            val s = watchSyncRepository.refreshConnection()
            _statusMsg.value = if (s.isConnected) "NODE RESPONDED: ${s.connectedNodeName ?: "WATCH"}" else "NO CONNECTED WATCH NODE"
        }
    }

    fun pushAllToWatch() {
        viewModelScope.launch {
            val plans = workoutDao.getAll().mapNotNull {
                runCatching { json.decodeFromString<WorkoutPlan>(it.planJson) }.getOrNull()
            }
            val result = watchSyncRepository.pushAllToWatch(
                profile = prefsRepo.getProfile(),
                zones = prefsRepo.getZones(),
                rules = prefsRepo.getAlertRules(),
                workouts = plans
            )
            _statusMsg.value = result.fold(
                onSuccess = { if (it.isConnected) "ALL DATA SYNCED" else "QUEUED FOR WATCH" },
                onFailure = { "SYNC ERROR" }
            )
        }
    }

    fun pullWatchLogs() {
        viewModelScope.launch {
            val sent = watchSyncRepository.requestWatchLogSync()
            _statusMsg.value = if (sent) "REQUESTED WATCH LOGS" else "WATCH OFFLINE"
        }
    }

    fun loadLogText(sessionId: String, onLoaded: (String) -> Unit) {
        viewModelScope.launch {
            onLoaded(wearRunLogRepository.readLogText(sessionId))
        }
    }

    fun deleteRunLog(sessionId: String) {
        viewModelScope.launch {
            wearRunLogRepository.deleteLog(sessionId)
        }
    }
}

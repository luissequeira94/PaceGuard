package dev.paceguard.app.wear.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.wear.data.PendingUploadDao
import dev.paceguard.app.wear.data.SyncedWorkoutDao
import dev.paceguard.app.wear.data.WearConfigDao
import dev.paceguard.app.wear.data.WearConfigEntity
import dev.paceguard.app.wear.permissions.WearPermissionProvider
import dev.paceguard.app.wear.service.ActiveRunStateHolder
import dev.paceguard.app.wear.service.ActiveRunUiState
import dev.paceguard.app.wear.service.PaceGuardRunService
import dev.paceguard.app.wear.sync.WearSessionUploader
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.RunMode
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class PreRunGpsStatus(
    val isLocked: Boolean = false,
    val accuracyMeters: Float? = null,
    val isSearching: Boolean = false,
    val hasPermission: Boolean = false
)

sealed interface PreviewTarget {
    data object FreeRun : PreviewTarget
    data class Workout(val workoutId: String) : PreviewTarget
}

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

    val z2CapBpm: StateFlow<Int> = wearConfigDao.observe()
        .map { cfg ->
            val zones = cfg?.zonesJson?.let {
                runCatching { json.decodeFromString<HeartRateZones>(it) }.getOrNull()
            } ?: HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
            zones.z2.maxBpm
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            HeartRateZoneCalculator.calculateKarvonenZones(56, 188).z2.maxBpm
        )

    val distanceUnit: StateFlow<DistanceUnit> = wearConfigDao.observe()
        .map { cfg ->
            cfg?.profileJson?.let {
                runCatching { json.decodeFromString<AthleteProfile>(it).distanceUnit }.getOrNull()
            } ?: DistanceUnit.KM
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DistanceUnit.KM)

    private val _previewTarget = MutableStateFlow<PreviewTarget?>(null)
    val previewTarget: StateFlow<PreviewTarget?> = _previewTarget.asStateFlow()

    fun selectPreview(target: PreviewTarget) {
        _previewTarget.value = target
    }

    fun clearPreview() {
        _previewTarget.value = null
    }

    private val _gpsStatus = MutableStateFlow(
        PreRunGpsStatus(hasPermission = WearPermissionProvider.hasFineLocation(context))
    )
    val gpsStatus: StateFlow<PreRunGpsStatus> = _gpsStatus.asStateFlow()

    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val locationManager by lazy { context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager }
    private var gpsCallback: LocationCallback? = null
    private var hardwareGpsListener: android.location.LocationListener? = null

    init {
        viewModelScope.launch {
            sessionUploader.retryPendingUploads()
        }
    }

    @SuppressLint("MissingPermission")
    fun startPreRunGpsProbe() {
        val hasPerm = WearPermissionProvider.hasFineLocation(context)
        if (!hasPerm) {
            _gpsStatus.value = PreRunGpsStatus(hasPermission = false)
            return
        }
        if (gpsCallback != null) return

        _gpsStatus.value = _gpsStatus.value.copy(isSearching = true, hasPermission = true)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val acc = if (loc.hasAccuracy()) loc.accuracy else return
                val locked = acc > 0f && acc <= 30f
                _gpsStatus.value = PreRunGpsStatus(
                    isLocked = locked,
                    accuracyMeters = acc,
                    isSearching = !locked,
                    hasPermission = true
                )
            }
        }
        gpsCallback = callback
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_500L)
            .setMinUpdateIntervalMillis(1_000L)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(1_000L)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .setWaitForAccurateLocation(false)
            .build()
        runCatching {
            fusedLocationClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
        }

        val hwListener = android.location.LocationListener { loc ->
            val acc = if (loc.hasAccuracy()) loc.accuracy else return@LocationListener
            val locked = acc > 0f && acc <= 30f
            _gpsStatus.value = PreRunGpsStatus(
                isLocked = locked,
                accuracyMeters = acc,
                isSearching = !locked,
                hasPermission = true
            )
        }
        hardwareGpsListener = hwListener
        runCatching {
            if (locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    android.location.LocationManager.GPS_PROVIDER,
                    1_500L,
                    0f,
                    hwListener,
                    Looper.getMainLooper()
                )
            }
        }
    }

    fun stopPreRunGpsProbe() {
        gpsCallback?.let { cb ->
            runCatching { fusedLocationClient.removeLocationUpdates(cb) }
        }
        gpsCallback = null
        hardwareGpsListener?.let { listener ->
            runCatching { locationManager.removeUpdates(listener) }
        }
        hardwareGpsListener = null
        _gpsStatus.value = _gpsStatus.value.copy(isSearching = false)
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
        stopPreRunGpsProbe()
        val intent = Intent(context, PaceGuardRunService::class.java).apply {
            action = PaceGuardRunService.ACTION_START
            putExtra(PaceGuardRunService.EXTRA_FREE_RUN, true)
            putExtra(PaceGuardRunService.EXTRA_RUN_MODE, selectedMode.value.name)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun startWorkout(workoutId: String) {
        stopPreRunGpsProbe()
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

    override fun onCleared() {
        stopPreRunGpsProbe()
        super.onCleared()
    }
}

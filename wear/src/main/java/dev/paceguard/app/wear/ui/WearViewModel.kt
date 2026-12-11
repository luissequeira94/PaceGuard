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
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.RunMode
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

data class WearWorkoutRow(
    val id: String,
    val upperName: String,
    val stepCount: Int,
    val scheduleLabel: String
)

data class WearHomeWorkouts(
    val todays: List<WearWorkoutRow> = emptyList(),
    val upcoming: List<WearWorkoutRow> = emptyList(),
    val library: List<WearWorkoutRow> = emptyList()
)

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

    private val wearConfigFlow: StateFlow<WearConfigEntity?> = wearConfigDao.observe()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val workouts: StateFlow<List<WorkoutPlan>> = syncedWorkoutDao.observeAll()
        .map { entities ->
            val parsed = entities.mapNotNull { e ->
                runCatching { json.decodeFromString<WorkoutPlan>(e.planJson) }.getOrNull()
            }
            parsed.ifEmpty { StarterWorkouts.defaultTemplates() }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StarterWorkouts.defaultTemplates())

    val homeWorkouts: StateFlow<WearHomeWorkouts> = workouts
        .map { list -> buildHomeWorkouts(list) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            buildHomeWorkouts(StarterWorkouts.defaultTemplates())
        )

    val selectedMode: StateFlow<RunMode> = wearConfigFlow
        .map { cfg ->
            cfg?.selectedRunMode?.let {
                runCatching { RunMode.valueOf(it) }.getOrDefault(RunMode.SIDECAR)
            } ?: RunMode.SIDECAR
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RunMode.SIDECAR)

    val pendingUploadsCount: StateFlow<Int> = combine(
        pendingUploadDao.observePendingCount(),
        sessionUploader.pendingRunLogCount
    ) { runs, logs -> runs + logs }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val z2CapBpm: StateFlow<Int> = wearConfigFlow
        .map { cfg ->
            val zones = cfg?.zonesJson?.let {
                runCatching { json.decodeFromString<HeartRateZones>(it) }.getOrNull()
            } ?: HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
            zones.z2.maxBpm
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            HeartRateZoneCalculator.calculateKarvonenZones(56, 188).z2.maxBpm
        )

    val distanceUnit: StateFlow<DistanceUnit> = wearConfigFlow
        .map { cfg ->
            cfg?.profileJson?.let {
                runCatching { json.decodeFromString<AthleteProfile>(it).distanceUnit }.getOrNull()
            } ?: DistanceUnit.KM
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DistanceUnit.KM)

    val alertRules: StateFlow<AlertRules> = wearConfigFlow
        .map { cfg ->
            cfg?.alertRulesJson?.let {
                runCatching { json.decodeFromString<AlertRules>(it) }.getOrNull()
            } ?: AlertRules()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlertRules())

    val lastPhoneSyncMs: StateFlow<Long> = wearConfigFlow
        .map { cfg -> cfg?.lastSyncedEpochMs ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _previewTarget = MutableStateFlow<PreviewTarget?>(null)
    val previewTarget: StateFlow<PreviewTarget?> = _previewTarget.asStateFlow()

    fun selectPreview(target: PreviewTarget) {
        _previewTarget.value = target
    }

    fun clearPreview() {
        _previewTarget.value = null
    }

    private val _gpsStatus = MutableStateFlow(
        PreRunGpsStatus(hasPermission = WearPermissionProvider.hasAnyLocation(context))
    )
    val gpsStatus: StateFlow<PreRunGpsStatus> = _gpsStatus.asStateFlow()

    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val locationManager by lazy { context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager }
    private var gpsCallback: LocationCallback? = null
    private var hardwareGpsListener: android.location.LocationListener? = null
    private var probeHighAccuracy: Boolean = false
    private var probeTimeoutJob: Job? = null

    init {
        viewModelScope.launch {
            sessionUploader.retryPendingUploads()
        }
    }

    @SuppressLint("MissingPermission")
    fun startPreRunGpsProbe(highAccuracyHardware: Boolean = false) {
        val hasPerm = WearPermissionProvider.hasAnyLocation(context)
        if (!hasPerm) {
            val next = PreRunGpsStatus(hasPermission = false)
            if (_gpsStatus.value != next) _gpsStatus.value = next
            return
        }
        if (gpsCallback != null) {
            if (highAccuracyHardware == probeHighAccuracy) return
            stopPreRunGpsProbe()
        }
        probeHighAccuracy = highAccuracyHardware

        val searching = _gpsStatus.value.copy(isSearching = true, hasPermission = true)
        if (_gpsStatus.value != searching) _gpsStatus.value = searching

        fun publishAccuracy(rawAcc: Float, isGpsProvider: Boolean) {
            val quantizedAcc = rawAcc.roundToInt().toFloat()
            val locked = quantizedAcc <= 50f || (isGpsProvider && quantizedAcc <= 250f)
            val next = PreRunGpsStatus(
                isLocked = locked,
                accuracyMeters = quantizedAcc,
                isSearching = !locked,
                hasPermission = true
            )
            if (_gpsStatus.value != next) {
                _gpsStatus.value = next
            }
            if (locked && !highAccuracyHardware) {
                probeTimeoutJob?.cancel()
                probeTimeoutJob = viewModelScope.launch {
                    delay(8_000L)
                    stopPreRunGpsProbe()
                }
            }
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 25f
                publishAccuracy(acc, isGpsProvider = loc.provider == android.location.LocationManager.GPS_PROVIDER)
            }
        }
        gpsCallback = callback
        val req = if (highAccuracyHardware) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_500L)
                .setMinUpdateIntervalMillis(1_500L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(2_000L)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .setWaitForAccurateLocation(false)
                .build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 5_000L)
                .setMinUpdateIntervalMillis(3_000L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(5_000L)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .build()
        }
        runCatching {
            fusedLocationClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
        }

        if (highAccuracyHardware && WearPermissionProvider.hasFineLocation(context)) {
            val hwListener = android.location.LocationListener { loc ->
                val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 25f
                publishAccuracy(acc, isGpsProvider = true)
            }
            hardwareGpsListener = hwListener
            runCatching {
                if (locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        android.location.LocationManager.GPS_PROVIDER,
                        2_500L,
                        0f,
                        hwListener,
                        Looper.getMainLooper()
                    )
                }
            }
        }

        probeTimeoutJob?.cancel()
        probeTimeoutJob = viewModelScope.launch {
            delay(if (highAccuracyHardware) 60_000L else 30_000L)
            stopPreRunGpsProbe()
        }
    }

    fun stopPreRunGpsProbe() {
        probeTimeoutJob?.cancel()
        probeTimeoutJob = null
        gpsCallback?.let { cb ->
            runCatching { fusedLocationClient.removeLocationUpdates(cb) }
        }
        gpsCallback = null
        hardwareGpsListener?.let { listener ->
            runCatching { locationManager.removeUpdates(listener) }
        }
        hardwareGpsListener = null
        probeHighAccuracy = false
        val stopped = _gpsStatus.value.copy(isSearching = false)
        if (_gpsStatus.value != stopped) _gpsStatus.value = stopped
    }

    private fun updateWearConfig(transform: (WearConfigEntity) -> WearConfigEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = wearConfigDao.get() ?: run {
                val p = AthleteProfile()
                val z = HeartRateZoneCalculator.calculateKarvonenZones(p.restingHr, p.maxHr)
                WearConfigEntity(
                    id = 1,
                    profileJson = json.encodeToString(p),
                    zonesJson = json.encodeToString(z),
                    alertRulesJson = json.encodeToString(AlertRules()),
                    lastSyncedEpochMs = 0L
                )
            }
            wearConfigDao.upsert(transform(existing))
        }
    }

    fun toggleRunMode() {
        updateWearConfig { cfg ->
            val current = runCatching { RunMode.valueOf(cfg.selectedRunMode) }.getOrDefault(RunMode.SIDECAR)
            val next = if (current == RunMode.SIDECAR) RunMode.STANDALONE else RunMode.SIDECAR
            cfg.copy(selectedRunMode = next.name)
        }
    }

    fun toggleDistanceUnit() {
        updateWearConfig { cfg ->
            val profile = runCatching { json.decodeFromString<AthleteProfile>(cfg.profileJson) }
                .getOrDefault(AthleteProfile())
            val nextUnit = if (profile.distanceUnit == DistanceUnit.KM) DistanceUnit.MI else DistanceUnit.KM
            cfg.copy(profileJson = json.encodeToString(profile.copy(distanceUnit = nextUnit)))
        }
    }

    fun toggleVoiceEnabled() {
        updateWearConfig { cfg ->
            val rules = runCatching { json.decodeFromString<AlertRules>(cfg.alertRulesJson) }
                .getOrDefault(AlertRules())
            cfg.copy(alertRulesJson = json.encodeToString(rules.copy(voiceEnabled = !rules.voiceEnabled)))
        }
    }

    fun toggleHapticsEnabled() {
        updateWearConfig { cfg ->
            val rules = runCatching { json.decodeFromString<AlertRules>(cfg.alertRulesJson) }
                .getOrDefault(AlertRules())
            cfg.copy(alertRulesJson = json.encodeToString(rules.copy(hapticsEnabled = !rules.hapticsEnabled)))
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
            sessionUploader.retryPendingUploads(isRunActive = activeRunState.value.isActive)
        }
    }

    override fun onCleared() {
        stopPreRunGpsProbe()
        super.onCleared()
    }

    private fun buildHomeWorkouts(list: List<WorkoutPlan>): WearHomeWorkouts {
        val todayIso = LocalDate.now().toString()
        val tomorrowIso = LocalDate.now().plusDays(1).toString()
        val fmt = DateTimeFormatter.ofPattern("MMM dd", Locale.getDefault())

        fun toRow(plan: WorkoutPlan, includeScheduleDate: Boolean): WearWorkoutRow {
            val steps = WorkoutFlattener.flatten(plan).size
            val sched = if (!includeScheduleDate) {
                ""
            } else {
                val iso = plan.scheduledDateIso
                when {
                    iso == null -> ""
                    iso == todayIso -> "TODAY"
                    iso == tomorrowIso -> "TOMORROW"
                    else -> runCatching {
                        LocalDate.parse(iso).format(fmt).uppercase()
                    }.getOrElse { iso }
                }
            }
            return WearWorkoutRow(
                id = plan.id,
                upperName = plan.name.uppercase(),
                stepCount = steps,
                scheduleLabel = sched
            )
        }

        val todays = list.filter { it.scheduledDateIso == todayIso }
            .map { toRow(it, includeScheduleDate = true) }
        val upcoming = list.filter { it.scheduledDateIso != null && it.scheduledDateIso!! > todayIso }
            .sortedBy { it.scheduledDateIso }
            .map { toRow(it, includeScheduleDate = true) }
        val library = list.filter { it.scheduledDateIso == null || it.scheduledDateIso!! < todayIso }
            .map { toRow(it, includeScheduleDate = false) }

        return WearHomeWorkouts(todays = todays, upcoming = upcoming, library = library)
    }
}

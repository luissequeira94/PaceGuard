package dev.paceguard.app.ui.run

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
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
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.run.PhoneRunService
import dev.paceguard.app.run.PhoneRunStateHolder
import dev.paceguard.app.run.PhoneRunUiState
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import kotlin.math.roundToInt

data class PhonePreRunGpsStatus(
    val isLocked: Boolean = false,
    val accuracyMeters: Float? = null,
    val isSearching: Boolean = false,
    val hasPermission: Boolean = false
)

@HiltViewModel
class PhoneRunViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workoutDao: WorkoutDao,
    private val prefsRepo: AthletePreferencesRepository,
    private val stateHolder: PhoneRunStateHolder,
    private val json: Json
) : ViewModel() {

    val runState: StateFlow<PhoneRunUiState> = stateHolder.state

    val profile: StateFlow<AthleteProfile> = prefsRepo.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AthleteProfile())

    private val _selectedWorkout = MutableStateFlow<WorkoutPlan?>(null)
    val selectedWorkout: StateFlow<WorkoutPlan?> = _selectedWorkout.asStateFlow()

    private val _gpsStatus = MutableStateFlow(
        PhonePreRunGpsStatus(hasPermission = hasAnyLocation())
    )
    val gpsStatus: StateFlow<PhonePreRunGpsStatus> = _gpsStatus.asStateFlow()

    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val locationManager by lazy { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private var gpsCallback: LocationCallback? = null
    private var hardwareGpsListener: LocationListener? = null
    private var probeTimeoutJob: Job? = null

    fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasAnyLocation(): Boolean =
        hasFineLocation() ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun loadWorkout(workoutIdArg: String?) {
        viewModelScope.launch {
            val zones = prefsRepo.getZones()
            _selectedWorkout.value = when (workoutIdArg) {
                null, "free", "active" -> WorkoutFlattener.freeHrCappedPlan(zones.z2.maxBpm)
                else -> {
                    val entity = workoutDao.getById(workoutIdArg)
                    entity?.let { runCatching { json.decodeFromString<WorkoutPlan>(it.planJson) }.getOrNull() }
                        ?: StarterWorkouts.defaultTemplates().firstOrNull { it.id == workoutIdArg }
                        ?: WorkoutFlattener.freeHrCappedPlan(zones.z2.maxBpm)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startPreRunGpsProbe() {
        val hasPerm = hasAnyLocation()
        if (!hasPerm) {
            val next = PhonePreRunGpsStatus(hasPermission = false)
            if (_gpsStatus.value != next) _gpsStatus.value = next
            return
        }
        if (gpsCallback != null) return

        val searching = _gpsStatus.value.copy(isSearching = true, hasPermission = true)
        if (_gpsStatus.value != searching) _gpsStatus.value = searching

        fun publishAccuracy(rawAcc: Float) {
            val quantizedAcc = rawAcc.roundToInt().toFloat()
            val locked = quantizedAcc <= 50f
            val next = PhonePreRunGpsStatus(
                isLocked = locked,
                accuracyMeters = quantizedAcc,
                isSearching = !locked,
                hasPermission = true
            )
            if (_gpsStatus.value != next) {
                _gpsStatus.value = next
            }
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 25f
                publishAccuracy(acc)
            }
        }
        gpsCallback = callback
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_500L)
            .setMinUpdateIntervalMillis(1_500L)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(2_000L)
            .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
            .setWaitForAccurateLocation(false)
            .build()
        runCatching {
            fusedLocationClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
        }

        if (hasFineLocation()) {
            val hwListener = LocationListener { loc ->
                val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 25f
                publishAccuracy(acc)
            }
            hardwareGpsListener = hwListener
            runCatching {
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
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
            delay(60_000L)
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
        val stopped = _gpsStatus.value.copy(isSearching = false)
        if (_gpsStatus.value != stopped) _gpsStatus.value = stopped
    }

    fun startWorkout(workoutId: String?) {
        stopPreRunGpsProbe()
        val isFree = workoutId == null || workoutId == "free"
        val intent = Intent(context, PhoneRunService::class.java).apply {
            action = PhoneRunService.ACTION_START
            if (!isFree) {
                putExtra(PhoneRunService.EXTRA_WORKOUT_ID, workoutId)
            }
            putExtra(PhoneRunService.EXTRA_FREE_RUN, isFree)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun pauseOrResume() {
        context.startService(
            Intent(context, PhoneRunService::class.java).apply {
                action = PhoneRunService.ACTION_PAUSE_RESUME
            }
        )
    }

    fun skipBlock() {
        context.startService(
            Intent(context, PhoneRunService::class.java).apply {
                action = PhoneRunService.ACTION_SKIP_BLOCK
            }
        )
    }

    fun toggleMute() {
        context.startService(
            Intent(context, PhoneRunService::class.java).apply {
                action = PhoneRunService.ACTION_TOGGLE_MUTE
            }
        )
    }

    fun stopAndSaveRun() {
        context.startService(
            Intent(context, PhoneRunService::class.java).apply {
                action = PhoneRunService.ACTION_STOP_AND_SAVE
            }
        )
    }

    fun discardRun() {
        context.startService(
            Intent(context, PhoneRunService::class.java).apply {
                action = PhoneRunService.ACTION_DISCARD
            }
        )
    }

    fun consumeFinishedRunId() {
        stateHolder.consumeFinishedRunId()
    }

    override fun onCleared() {
        stopPreRunGpsProbe()
        super.onCleared()
    }
}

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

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
            _gpsStatus.value = PhonePreRunGpsStatus(hasPermission = false)
            return
        }
        if (gpsCallback != null) return

        _gpsStatus.value = _gpsStatus.value.copy(isSearching = true, hasPermission = true)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 25f
                val locked = acc <= 50f
                _gpsStatus.value = PhonePreRunGpsStatus(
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
            .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
            .setWaitForAccurateLocation(false)
            .build()
        runCatching {
            fusedLocationClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
        }

        if (hasFineLocation()) {
            val hwListener = LocationListener { loc ->
                val acc = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else 25f
                val locked = acc <= 50f
                _gpsStatus.value = PhonePreRunGpsStatus(
                    isLocked = locked,
                    accuracyMeters = acc,
                    isSearching = !locked,
                    hasPermission = true
                )
            }
            hardwareGpsListener = hwListener
            runCatching {
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1_500L,
                        0f,
                        hwListener,
                        Looper.getMainLooper()
                    )
                }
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

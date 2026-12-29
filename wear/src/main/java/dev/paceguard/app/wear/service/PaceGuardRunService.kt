package dev.paceguard.app.wear.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.MeasureClient
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DeltaDataType
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.wear.R
import dev.paceguard.app.wear.WearMainActivity
import dev.paceguard.app.wear.data.SyncedWorkoutDao
import dev.paceguard.app.wear.data.WearConfigDao
import dev.paceguard.app.wear.feedback.CoachingAudioHapticEngine
import dev.paceguard.app.wear.permissions.WearPermissionProvider
import dev.paceguard.app.wear.sync.WearSessionUploader
import dev.paceguard.shared.engine.AlertHysteresisEngine
import dev.paceguard.shared.engine.GpsFix
import dev.paceguard.shared.engine.GpsPaceSmoother
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.engine.IntervalStateMachine
import dev.paceguard.shared.engine.RollingCadenceEstimator
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.AlertEventLog
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AlertType
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.CadenceSample
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.HrSample
import dev.paceguard.shared.model.RoutePoint
import dev.paceguard.shared.model.RunMode
import dev.paceguard.shared.model.SessionUploadEnvelope
import dev.paceguard.shared.model.SidecarSessionLog
import dev.paceguard.shared.model.SpeedSample
import dev.paceguard.shared.model.StandaloneSessionBundle
import dev.paceguard.shared.model.StarterWorkouts
import dev.paceguard.shared.model.WearRunLogMeta
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Dual-Mode Wear OS Foreground Running Service.
 * Strictly NEVER invokes Wear Health Services ExerciseClient so native trackers (OHealth/Samsung)
 * continue running undisturbed in Sidecar Mode.
 */
@AndroidEntryPoint
class PaceGuardRunService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "dev.paceguard.wear.START"
        const val ACTION_PAUSE_RESUME = "dev.paceguard.wear.PAUSE_RESUME"
        const val ACTION_SKIP_BLOCK = "dev.paceguard.wear.SKIP_BLOCK"
        const val ACTION_TOGGLE_MUTE = "dev.paceguard.wear.TOGGLE_MUTE"
        const val ACTION_STOP_AND_SAVE = "dev.paceguard.wear.STOP_AND_SAVE"

        const val EXTRA_WORKOUT_ID = "extra_workout_id"
        const val EXTRA_RUN_MODE = "extra_run_mode"
        const val EXTRA_FREE_RUN = "extra_free_run"

        private const val CHANNEL_ID = "paceguard_active_run"
        private const val NOTIFICATION_ID = 4012
        private const val WAKE_LOCK_TIMEOUT_MS = 4 * 60 * 60 * 1000L // 4 hours max
    }

    @Inject lateinit var stateHolder: ActiveRunStateHolder
    @Inject lateinit var syncedWorkoutDao: SyncedWorkoutDao
    @Inject lateinit var wearConfigDao: WearConfigDao
    @Inject lateinit var sessionUploader: WearSessionUploader
    @Inject lateinit var audioHapticEngine: CoachingAudioHapticEngine
    @Inject lateinit var runLogStore: WearRunLogStore
    @Inject lateinit var json: Json

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationManager: LocationManager
    private lateinit var sensorManager: SensorManager
    private lateinit var measureClient: MeasureClient
    private var wakeLock: PowerManager.WakeLock? = null

    private val gpsSmoother = GpsPaceSmoother(maxAccuracyMeters = 250f, maxPlausibleSpeedMps = 12.0)
    private val runLogRecorder = WearRunLogRecorder()
    private var activeLogFile: File? = null
    private val cadenceEstimator = RollingCadenceEstimator()
    private var stateMachine: IntervalStateMachine? = null
    private val alertEngine = AlertHysteresisEngine()
    @Volatile private var isRunPaused: Boolean = false
    @Volatile private var lastGoodHardwareGpsElapsedMs: Long = 0L
    @Volatile private var lastGoodHardwareGpsAccuracy: Float = Float.MAX_VALUE
    @Volatile private var lastValidGpsFixElapsedMs: Long = 0L
    @Volatile private var lastGpsAccuracyMeters: Float? = null
    @Volatile private var lastFedFixElapsedMs: Long = 0L
    @Volatile private var lastFedProviderGroup: String? = null
    @Volatile private var stationaryDriftLoggedCount: Int = 0
    @Volatile private var rawHwFixes: Int = 0
    @Volatile private var rawGmsFixes: Int = 0
    @Volatile private var rawLmFusedFixes: Int = 0
    @Volatile private var loggedFixesCount: Int = 0
    @Volatile private var hrEventsCount: Int = 0
    @Volatile private var measureHrEventsCount: Int = 0
    @Volatile private var measureHrRegistered: Boolean = false
    @Volatile private var stepEventsCount: Int = 0
    @Volatile private var stepCounterBaseline: Long? = null
    @Volatile private var stepCounterDelta: Long = 0L
    @Volatile private var stepCounterFirstLogged: Boolean = false
    @Volatile private var lastTickLoggedSec: Long = -5L

    private val hrLock = Any()
    private var sensorHrBpm: Int? = null
    private var sensorHrLastElapsedMs: Long = 0L
    private var sensorHrLastChangeElapsedMs: Long = 0L
    private var sensorHrSameCount: Int = 0
    private var measureHrBpm: Int? = null
    private var measureHrLastElapsedMs: Long = 0L
    private var measureHrLastChangeElapsedMs: Long = 0L
    private var measureHrSameCount: Int = 0
    private var wasHrStuckLogged: Boolean = false

    private var runMode: RunMode = RunMode.SIDECAR
    private var sessionId: String = ""
    private var sessionStartMs: Long = 0L
    private var workoutPlan: WorkoutPlan = StarterWorkouts.hrCappedEasyRun()
    private var athleteProfile: AthleteProfile = AthleteProfile()
    private var hrZones: HeartRateZones = HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
    private var alertRules: AlertRules = AlertRules()

    private var latestHrBpm: Int? = null
    private var hrSum: Long = 0L
    private var hrCount: Int = 0
    private var hasLocationPermCached: Boolean = true
    private var isVoiceMuted: Boolean = false
    private var activeBanner: String? = null
    private var activeBannerZone: Int = 2
    private var bannerClearAtMs: Long = 0L

    private val hrHistory = mutableListOf<HrSample>()
    private val speedHistory = mutableListOf<SpeedSample>()
    private val cadenceHistory = mutableListOf<CadenceSample>()
    private val routeHistory = mutableListOf<RoutePoint>()
    private val alertHistory = mutableListOf<AlertEventLog>()

    private val gpsLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocationUpdate(location, sourceTag = "HW_GPS")
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        override fun onProviderEnabled(provider: String) {
            runLogRecorder.log("LOC_PROV", "HW_GPS enabled")
        }
        override fun onProviderDisabled(provider: String) {
            runLogRecorder.log("LOC_PROV", "HW_GPS disabled")
        }
    }

    private val lmFusedLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocationUpdate(location, sourceTag = "LM_FUSED")
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        override fun onProviderEnabled(provider: String) {
            runLogRecorder.log("LOC_PROV", "LM_FUSED enabled")
        }
        override fun onProviderDisabled(provider: String) {
            runLogRecorder.log("LOC_PROV", "LM_FUSED disabled")
        }
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (loc in result.locations.sortedBy { it.elapsedRealtimeNanos }) {
                handleLocationUpdate(loc, sourceTag = "GMS_FUSED")
            }
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            runLogRecorder.log("LOC_AVAIL", "isLocationAvailable=${availability.isLocationAvailable}")
        }
    }

    private val hrMeasureCallback = object : MeasureCallback {
        override fun onAvailabilityChanged(dataType: DeltaDataType<*, *>, availability: Availability) {
            runLogRecorder.log("MEASURE_HR_AVAIL", "avail=$availability")
        }

        override fun onDataReceived(data: DataPointContainer) {
            val points = data.getData(DataType.HEART_RATE_BPM)
            val latest = points.lastOrNull() ?: return
            val bpm = latest.value.roundToInt()
            if (bpm in 30..240) {
                measureHrEventsCount++
                if (measureHrEventsCount == 1) {
                    runLogRecorder.log("SENSOR_FIRST", "MEASURE_HR=$bpm bpm")
                }
                updateMeasureHr(bpm, SystemClock.elapsedRealtime())
            }
        }
    }

    private fun updateSensorHr(bpm: Int, elapsedMs: Long) {
        synchronized(hrLock) {
            if (sensorHrBpm == bpm) {
                sensorHrSameCount++
            } else {
                sensorHrBpm = bpm
                sensorHrSameCount = 1
                sensorHrLastChangeElapsedMs = elapsedMs
            }
            sensorHrLastElapsedMs = elapsedMs
        }
    }

    private fun updateMeasureHr(bpm: Int, elapsedMs: Long) {
        synchronized(hrLock) {
            if (measureHrBpm == bpm) {
                measureHrSameCount++
            } else {
                measureHrBpm = bpm
                measureHrSameCount = 1
                measureHrLastChangeElapsedMs = elapsedMs
            }
            measureHrLastElapsedMs = elapsedMs
        }
    }

    private fun resolveLiveHeartRate(
        elapsedNow: Long,
        isMoving: Boolean,
        totalElapsedSec: Long
    ): Triple<Int?, Boolean, Int?> {
        val selectedSrc: String
        val selectedBpm: Int?
        val isStuck: Boolean
        val sHr: Int?
        val mHr: Int?
        val sameSec: Long
        var transitionToLog: String? = null

        synchronized(hrLock) {
            sHr = sensorHrBpm
            mHr = measureHrBpm
            val sensorFresh = sensorHrBpm != null && (elapsedNow - sensorHrLastElapsedMs) <= 15_000L
            val measureFresh = measureHrBpm != null && (elapsedNow - measureHrLastElapsedMs) <= 15_000L
            val sensorStuck = sensorFresh && sensorHrSameCount >= 25 &&
                (elapsedNow - sensorHrLastChangeElapsedMs) >= 25_000L &&
                (isMoving || totalElapsedSec >= 30L)
            val measureStuck = measureFresh && measureHrSameCount >= 25 &&
                (elapsedNow - measureHrLastChangeElapsedMs) >= 25_000L &&
                (isMoving || totalElapsedSec >= 30L)

            when {
                measureFresh && !measureStuck -> {
                    selectedSrc = "MEASURE_HR"
                    selectedBpm = measureHrBpm
                    isStuck = false
                    sameSec = (elapsedNow - measureHrLastChangeElapsedMs) / 1_000L
                }
                sensorFresh && !sensorStuck -> {
                    selectedSrc = "SENSOR_HR"
                    selectedBpm = sensorHrBpm
                    isStuck = false
                    sameSec = (elapsedNow - sensorHrLastChangeElapsedMs) / 1_000L
                }
                measureFresh -> {
                    selectedSrc = "MEASURE_HR"
                    selectedBpm = measureHrBpm
                    isStuck = true
                    sameSec = (elapsedNow - measureHrLastChangeElapsedMs) / 1_000L
                }
                sensorFresh -> {
                    selectedSrc = "SENSOR_HR"
                    selectedBpm = sensorHrBpm
                    isStuck = true
                    sameSec = (elapsedNow - sensorHrLastChangeElapsedMs) / 1_000L
                }
                else -> {
                    selectedSrc = "NONE"
                    selectedBpm = null
                    isStuck = false
                    sameSec = 0L
                }
            }

            if (isStuck && !wasHrStuckLogged) {
                wasHrStuckLogged = true
                transitionToLog = "HR_STUCK|src=$selectedSrc bpm=$selectedBpm sensorHr=$sHr measureHr=$mHr sameSec=${sameSec}s"
            } else if (!isStuck && wasHrStuckLogged && selectedBpm != null) {
                wasHrStuckLogged = false
                transitionToLog = "HR_RECOVERED|src=$selectedSrc bpm=$selectedBpm"
            }
        }

        if (transitionToLog != null) {
            val parts = transitionToLog!!.split("|", limit = 2)
            runLogRecorder.log(parts[0], parts[1])
        }
        return Triple(selectedBpm, isStuck, mHr)
    }

    private fun handleLocationUpdate(loc: Location, sourceTag: String) {
        when (sourceTag) {
            "HW_GPS" -> rawHwFixes++
            "GMS_FUSED" -> rawGmsFixes++
            "LM_FUSED" -> rawLmFusedFixes++
        }

        val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val elapsedAgeMs = if (loc.elapsedRealtimeNanos > 0L) {
            (nowElapsedNanos - loc.elapsedRealtimeNanos) / 1_000_000L
        } else {
            -1L
        }
        val wallAgeMs = if (loc.time > 0L) System.currentTimeMillis() - loc.time else -1L

        val rawAccuracy = if (loc.hasAccuracy()) loc.accuracy else null
        val effectiveAccuracy = if (rawAccuracy != null && rawAccuracy > 0f) rawAccuracy else 25f
        val rawSpeed = if (loc.hasSpeed()) loc.speed else null

        if (sourceTag == "HW_GPS") {
            if (effectiveAccuracy <= 250f) {
                lastGoodHardwareGpsElapsedMs = nowElapsedMs
                lastGoodHardwareGpsAccuracy = effectiveAccuracy
            }
        } else if (
            (nowElapsedMs - lastGoodHardwareGpsElapsedMs) < 2_500L &&
            effectiveAccuracy >= lastGoodHardwareGpsAccuracy
        ) {
            if (loggedFixesCount < 40) {
                loggedFixesCount++
                val coordStr = "${"%.5f".format(Locale.US, loc.latitude)},${"%.5f".format(Locale.US, loc.longitude)}"
                val accStr = rawAccuracy?.let { "%.1f".format(Locale.US, it) } ?: "none"
                val spdStr = rawSpeed?.let { "%.2f".format(Locale.US, it) } ?: "none"
                runLogRecorder.log(
                    "LOC_FIX",
                    "src=$sourceTag prov=${loc.provider} coord=$coordStr rawAcc=$accStr spd=$spdStr eAgeMs=$elapsedAgeMs wAgeMs=$wallAgeMs decision=SKIP_THROTTLED"
                )
            }
            return
        }

        lastGpsAccuracyMeters = rawAccuracy ?: effectiveAccuracy
        if (effectiveAccuracy <= 250f) {
            lastValidGpsFixElapsedMs = nowElapsedMs
        }

        if (isRunPaused) {
            if (loggedFixesCount < 40) {
                loggedFixesCount++
                runLogRecorder.log("LOC_FIX", "src=$sourceTag decision=SKIP_PAUSED")
            }
            return
        }

        if (lastFedFixElapsedMs > 0L && (nowElapsedMs - lastFedFixElapsedMs) < 400L) {
            if (loggedFixesCount < 40) {
                loggedFixesCount++
                val accStr = rawAccuracy?.let { "%.1f".format(Locale.US, it) } ?: "none"
                runLogRecorder.log(
                    "LOC_FIX",
                    "src=$sourceTag prov=${loc.provider} rawAcc=$accStr decision=SKIP_TOO_SOON_${nowElapsedMs - lastFedFixElapsedMs}ms"
                )
            }
            return
        }
        lastFedFixElapsedMs = nowElapsedMs

        val providerGroup = if (sourceTag == "HW_GPS") "HW_GPS" else "FUSED"
        if (lastFedProviderGroup != null && lastFedProviderGroup != providerGroup) {
            gpsSmoother.clearAnchor()
            runLogRecorder.log("PROVIDER_SWITCH", "$lastFedProviderGroup -> $providerGroup (re-anchored)")
        }
        lastFedProviderGroup = providerGroup

        val prevAccepted = gpsSmoother.currentSnapshot().acceptedFixes
        val dopplerSpeed = if (rawSpeed != null && rawSpeed >= 0f) rawSpeed else null
        val snap = gpsSmoother.onFix(
            GpsFix(
                lat = loc.latitude,
                lon = loc.longitude,
                accuracyMeters = effectiveAccuracy,
                timestampMs = nowElapsedMs,
                speedMps = dopplerSpeed
            )
        )
        val shouldLogFix = loggedFixesCount < 40 ||
            snap.lastDecision.startsWith("REJECT") ||
            snap.lastDecision == "REANCHORED" ||
            (snap.lastDecision == "STATIONARY_DRIFT" && (++stationaryDriftLoggedCount % 10 == 1)) ||
            (snap.lastDecision != "STATIONARY_DRIFT" && snap.acceptedFixes % 5 == 0)
        if (shouldLogFix) {
            loggedFixesCount++
            val coordStr = "${"%.5f".format(Locale.US, loc.latitude)},${"%.5f".format(Locale.US, loc.longitude)}"
            val accStr = rawAccuracy?.let { "%.1f".format(Locale.US, it) } ?: "none"
            val spdStr = rawSpeed?.let { "%.2f".format(Locale.US, it) } ?: "none"
            runLogRecorder.log(
                "LOC_FIX",
                "src=$sourceTag prov=${loc.provider} coord=$coordStr rawAcc=$accStr effAcc=${"%.1f".format(Locale.US, effectiveAccuracy)} spd=$spdStr eAgeMs=$elapsedAgeMs wAgeMs=$wallAgeMs decision=${snap.lastDecision} distM=${"%.1f".format(Locale.US, snap.cumulativeDistanceMeters)} pace=${snap.smoothedPaceSecPerKm} acc=${snap.acceptedFixes} rej=${snap.rejectedFixes}"
            )
        }
        if (runMode == RunMode.STANDALONE && snap.acceptedFixes > prevAccepted) {
            routeHistory += RoutePoint(
                timestampEpochMs = System.currentTimeMillis(),
                lat = loc.latitude,
                lon = loc.longitude,
                altitudeMeters = if (loc.hasAltitude()) loc.altitude else null,
                accuracyMeters = effectiveAccuracy
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        measureClient = HealthServices.getClient(this).measureClient
        audioHapticEngine.initialize()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val workoutId = intent.getStringExtra(EXTRA_WORKOUT_ID)
                val modeName = intent.getStringExtra(EXTRA_RUN_MODE) ?: RunMode.SIDECAR.name
                val isFreeRun = intent.getBooleanExtra(EXTRA_FREE_RUN, false)
                startRunSession(
                    workoutId = workoutId,
                    mode = runCatching { RunMode.valueOf(modeName) }.getOrDefault(RunMode.SIDECAR),
                    isFreeRun = isFreeRun
                )
            }
            ACTION_PAUSE_RESUME -> {
                val sm = stateMachine ?: return START_STICKY
                val now = System.currentTimeMillis()
                val currentDistMeters = gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters
                val snap = sm.tick(now, currentDistMeters, latestHrBpm, null).snapshot
                if (snap.isPaused) {
                    isRunPaused = false
                    lastFedProviderGroup = null
                    gpsSmoother.clearAnchor()
                    sm.resume(now)
                    runLogRecorder.log("STATE", "RESUME totalElapsed=${snap.totalActiveElapsedSec}s distM=${"%.1f".format(Locale.US, currentDistMeters)}")
                } else {
                    isRunPaused = true
                    lastFedProviderGroup = null
                    gpsSmoother.clearAnchor()
                    sm.pause(now)
                    runLogRecorder.log("STATE", "PAUSE totalElapsed=${snap.totalActiveElapsedSec}s distM=${"%.1f".format(Locale.US, currentDistMeters)}")
                }
            }
            ACTION_SKIP_BLOCK -> {
                val sm = stateMachine ?: return START_STICKY
                val now = System.currentTimeMillis()
                val res = sm.skipToNextBlock(now, gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters)
                runLogRecorder.log("ACTION", "SKIP_BLOCK finished=${res.finished} next=${res.newStep?.block?.label}")
                if (res.finished) {
                    finishAndPersistRun()
                } else if (res.newStep != null) {
                    val sig = alertEngine.buildIntervalTransitionSignal(
                        res.newStep!!.block,
                        res.newStep!!.repeatLabel,
                        now
                    )
                    emitSignal(sig, res.newStep!!.block.type, now)
                }
            }
            ACTION_TOGGLE_MUTE -> {
                isVoiceMuted = !isVoiceMuted
                stateHolder.update(stateHolder.state.value.copy(isVoiceMuted = isVoiceMuted))
            }
            ACTION_STOP_AND_SAVE -> {
                finishAndPersistRun()
            }
        }
        return START_STICKY
    }

    private fun startRunSession(workoutId: String?, mode: RunMode, isFreeRun: Boolean) {
        if (stateHolder.state.value.isActive) return

        startForegroundWithOngoingActivity("INITIALIZING")
        acquireWakeLock()

        serviceScope.launch {
            val cfg = wearConfigDao.get()
            athleteProfile = cfg?.profileJson?.let {
                runCatching { json.decodeFromString<AthleteProfile>(it) }.getOrNull()
            } ?: AthleteProfile()
            hrZones = cfg?.zonesJson?.let {
                runCatching { json.decodeFromString<HeartRateZones>(it) }.getOrNull()
            } ?: HeartRateZoneCalculator.calculateKarvonenZones(athleteProfile.restingHr, athleteProfile.maxHr)
            alertRules = cfg?.alertRulesJson?.let {
                runCatching { json.decodeFromString<AlertRules>(it) }.getOrNull()
            } ?: AlertRules()
            alertEngine.updateRules(alertRules)
            alertEngine.resetBlockState(clearCooldowns = true)

            workoutPlan = when {
                isFreeRun -> WorkoutFlattener.freeHrCappedPlan(hrZones.z2.maxBpm)
                workoutId != null -> {
                    val entity = syncedWorkoutDao.getById(workoutId)
                    entity?.let { runCatching { json.decodeFromString<WorkoutPlan>(it.planJson) }.getOrNull() }
                        ?: StarterWorkouts.defaultTemplates().firstOrNull { it.id == workoutId }
                        ?: StarterWorkouts.hrCappedEasyRun()
                }
                else -> StarterWorkouts.hrCappedEasyRun()
            }

            runMode = mode
            sessionId = UUID.randomUUID().toString()
            sessionStartMs = System.currentTimeMillis()
            latestHrBpm = null
            hrSum = 0L
            hrCount = 0
            hasLocationPermCached = WearPermissionProvider.hasAnyLocation(this@PaceGuardRunService)
            isVoiceMuted = false
            activeBanner = null
            hrHistory.clear()
            speedHistory.clear()
            cadenceHistory.clear()
            routeHistory.clear()
            alertHistory.clear()
            gpsSmoother.reset()
            cadenceEstimator.reset()
            isRunPaused = false
            lastGoodHardwareGpsElapsedMs = 0L
            lastGoodHardwareGpsAccuracy = Float.MAX_VALUE
            lastValidGpsFixElapsedMs = 0L
            lastGpsAccuracyMeters = null
            lastFedFixElapsedMs = 0L
            lastFedProviderGroup = null
            stationaryDriftLoggedCount = 0
            rawHwFixes = 0
            rawGmsFixes = 0
            rawLmFusedFixes = 0
            loggedFixesCount = 0
            hrEventsCount = 0
            measureHrEventsCount = 0
            measureHrRegistered = false
            stepEventsCount = 0
            stepCounterBaseline = null
            stepCounterDelta = 0L
            stepCounterFirstLogged = false
            lastTickLoggedSec = -5L
            synchronized(hrLock) {
                sensorHrBpm = null
                sensorHrLastElapsedMs = 0L
                sensorHrLastChangeElapsedMs = 0L
                sensorHrSameCount = 0
                measureHrBpm = null
                measureHrLastElapsedMs = 0L
                measureHrLastChangeElapsedMs = 0L
                measureHrSameCount = 0
                wasHrStuckLogged = false
            }

            val logFile = runLogStore.createActiveLogFile(sessionId)
            activeLogFile = logFile
            val appVer = resolveAppVersionString()
            val header = listOf(
                "=== PACEGUARD WEAR RUN LOG ===",
                "sessionId=$sessionId mode=${runMode.name} workout=${workoutPlan.name}",
                "device=${Build.MANUFACTURER} ${Build.MODEL} android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} app=$appVer",
                "perms fineLoc=${WearPermissionProvider.hasFineLocation(this@PaceGuardRunService)} coarseLoc=${WearPermissionProvider.hasCoarseLocation(this@PaceGuardRunService)} bgLoc=${WearPermissionProvider.hasBackgroundLocation(this@PaceGuardRunService)} hr=${WearPermissionProvider.hasHeartRate(this@PaceGuardRunService)} actRec=${WearPermissionProvider.hasActivityRecognition(this@PaceGuardRunService)} batteryUnrestricted=${WearPermissionProvider.isBatteryUnrestricted(this@PaceGuardRunService)}"
            )
            runLogRecorder.start(logFile, header)

            val sm = IntervalStateMachine(workoutPlan)
            val initSnap = sm.start(sessionStartMs)
            stateMachine = sm

            val startSignal = alertEngine.buildIntervalTransitionSignal(
                initSnap.activeStep.block,
                initSnap.activeStep.repeatLabel,
                sessionStartMs
            )
            emitSignal(startSignal, initSnap.activeStep.block.type, sessionStartMs)

            withContext(Dispatchers.Main) {
                registerSensors()
            }
            startTickerLoop()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerSensors() {
        val locEnabled = runCatching { locationManager.isLocationEnabled }.getOrDefault(false)
        val allProviders = runCatching { locationManager.allProviders.joinToString(",") }.getOrDefault("err")
        val hwGpsEnabled = runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val lmFusedEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
        } else {
            false
        }
        runLogRecorder.log(
            "LOC_REG",
            "anyLoc=${WearPermissionProvider.hasAnyLocation(this)} fineLoc=${WearPermissionProvider.hasFineLocation(this)} isLocEnabled=$locEnabled providers=[$allProviders] hwGpsEnabled=$hwGpsEnabled lmFusedEnabled=$lmFusedEnabled"
        )

        if (WearPermissionProvider.hasAnyLocation(this)) {
            if (WearPermissionProvider.hasFineLocation(this) && hwGpsEnabled) {
                runCatching {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1_000L,
                        0f,
                        gpsLocationListener,
                        Looper.getMainLooper()
                    )
                    runLogRecorder.log("LOC_REG", "HW_GPS registered")
                }.onFailure { e ->
                    runLogRecorder.log("LOC_REG", "HW_GPS ERR ${e.javaClass.simpleName}: ${e.message}")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lmFusedEnabled) {
                runCatching {
                    locationManager.requestLocationUpdates(
                        LocationManager.FUSED_PROVIDER,
                        1_000L,
                        0f,
                        lmFusedLocationListener,
                        Looper.getMainLooper()
                    )
                    runLogRecorder.log("LOC_REG", "LM_FUSED registered")
                }.onFailure { e ->
                    runLogRecorder.log("LOC_REG", "LM_FUSED ERR ${e.javaClass.simpleName}: ${e.message}")
                }
            }
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
                .setMinUpdateIntervalMillis(1_000L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(1_000L)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .setWaitForAccurateLocation(false)
                .build()
            runCatching {
                fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
                    .addOnSuccessListener {
                        runLogRecorder.log("LOC_REG", "GMS_FUSED_OK")
                    }
                    .addOnFailureListener { e ->
                        runLogRecorder.log("LOC_REG", "GMS_FUSED_ERR ${e.javaClass.simpleName}: ${e.message}")
                    }
            }.onFailure { e ->
                runLogRecorder.log("LOC_REG", "GMS_FUSED_CALL_ERR ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        val hrSensor = if (WearPermissionProvider.hasHeartRate(this)) {
            sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.also {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 1_000_000)
            }
        } else null
        var measureHrOk = false
        if (WearPermissionProvider.hasHeartRate(this)) {
            runCatching {
                measureClient.registerMeasureCallback(DataType.HEART_RATE_BPM, hrMeasureCallback)
                measureHrRegistered = true
                measureHrOk = true
            }.onFailure { e ->
                runLogRecorder.log("SENSOR_REG", "MEASURE_HR ERR ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        val stepDetSensor = if (WearPermissionProvider.hasActivityRecognition(this)) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.also {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 1_500_000)
            }
        } else null
        val stepCntSensor = if (WearPermissionProvider.hasActivityRecognition(this)) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.also {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 0)
            }
        } else null
        runLogRecorder.log(
            "SENSOR_REG",
            "hrSensor=${hrSensor != null} measureHr=$measureHrOk stepDet=${stepDetSensor != null} stepCnt=${stepCntSensor != null}"
        )
    }

    private fun startTickerLoop() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val elapsedNow = SystemClock.elapsedRealtime()
                val sm = stateMachine ?: break
                val paceSnap = gpsSmoother.currentSnapshot(elapsedNow)
                val cadence = cadenceEstimator.currentCadenceSpm(elapsedNow)
                val currentElapsedSec = stateMachine?.let { ((now - sessionStartMs) / 1000L).coerceAtLeast(0L) } ?: 0L
                val isMovingNow = paceSnap.smoothedSpeedMps >= 0.5 || cadence >= AlertHysteresisEngine.MIN_PLAUSIBLE_RUNNING_CADENCE_SPM
                val (hr, isHrStuck, currentMeasureHr) = resolveLiveHeartRate(elapsedNow, isMovingNow, currentElapsedSec)
                latestHrBpm = hr

                val tickResult = sm.tick(
                    nowMs = now,
                    cumulativeDistanceMeters = paceSnap.cumulativeDistanceMeters,
                    currentHrBpm = hr,
                    currentCadenceSpm = cadence
                )
                val snap = tickResult.snapshot

                if (!snap.isPaused) {
                    if (hr != null && hr > 30) {
                        hrHistory += HrSample(now, hr)
                        hrSum += hr
                        hrCount++
                    }
                    if (cadence >= AlertHysteresisEngine.MIN_PLAUSIBLE_RUNNING_CADENCE_SPM) {
                        cadenceHistory += CadenceSample(now, cadence)
                    }
                    if (runMode == RunMode.STANDALONE) {
                        speedHistory += SpeedSample(now, paceSnap.smoothedSpeedMps)
                    }
                }

                if (tickResult.transitioned) {
                    if (tickResult.finished) {
                        finishAndPersistRun()
                        break
                    } else if (tickResult.newStep != null) {
                        val sig = alertEngine.buildIntervalTransitionSignal(
                            tickResult.newStep!!.block,
                            tickResult.newStep!!.repeatLabel,
                            now
                        )
                        emitSignal(sig, tickResult.newStep!!.block.type, now)
                    }
                } else if (!snap.isPaused) {
                    val alert = alertEngine.evaluate(
                        nowMs = now,
                        block = snap.activeStep.block,
                        zones = hrZones,
                        currentHrBpm = hr,
                        smoothedPaceSecPerKm = paceSnap.smoothedPaceSecPerKm,
                        cadenceSpm = cadence,
                        fallbackCadenceFloorSpm = athleteProfile.targetCadenceFloorSpm,
                        unit = athleteProfile.distanceUnit
                    )
                    if (alert != null) {
                        sm.recordAlertForCurrentBlock()
                        emitSignal(alert, snap.activeStep.block.type, now)
                    }
                }

                if (now >= bannerClearAtMs) {
                    activeBanner = null
                }

                val zone = hr?.let { HeartRateZoneCalculator.classifyZone(it, hrZones) } ?: 0
                val avgHr = if (hrCount > 0) (hrSum.toDouble() / hrCount).roundToInt() else null
                val block = snap.activeStep.block
                val isGpsLockedNow = (elapsedNow - lastValidGpsFixElapsedMs) <= 15_000L && lastValidGpsFixElapsedMs > 0L

                if (snap.totalActiveElapsedSec - lastTickLoggedSec >= 5L) {
                    lastTickLoggedSec = snap.totalActiveElapsedSec
                    runLogRecorder.log(
                        "TICK",
                        "elapsed=${snap.totalActiveElapsedSec}s blk=${block.label} distM=${"%.1f".format(Locale.US, paceSnap.cumulativeDistanceMeters)} pace=${paceSnap.smoothedPaceSecPerKm} spd=${"%.2f".format(Locale.US, paceSnap.smoothedSpeedMps)} hr=$hr mHr=$currentMeasureHr hrStuck=$isHrStuck avgHr=$avgHr cad=$cadence gpsLock=$isGpsLockedNow acc=${lastGpsAccuracyMeters?.let { "%.1f".format(Locale.US, it) }} rx(hw=$rawHwFixes,gms=$rawGmsFixes,lm=$rawLmFusedFixes) accFix=${paceSnap.acceptedFixes} rejFix=${paceSnap.rejectedFixes} sensors(hr=$hrEventsCount,mHr=$measureHrEventsCount,stepDet=$stepEventsCount,stepCnt=$stepCounterDelta)"
                    )
                }

                val resolvedHrCap = block.hrCeilingBpm
                    ?: block.targetZone?.let { HeartRateZoneCalculator.hrCeilingForZone(it, hrZones) }

                stateHolder.update(
                    ActiveRunUiState(
                        isActive = true,
                        runMode = runMode,
                        workoutName = workoutPlan.name,
                        blockLabel = snap.activeStep.repeatLabel ?: block.label,
                        blockType = block.type,
                        nextBlockLabel = snap.nextStep?.let { it.repeatLabel ?: it.block.label },
                        isTimedBlock = snap.blockRemainingSec != null,
                        blockRemainingSec = snap.blockRemainingSec,
                        blockRemainingMeters = snap.blockRemainingMeters,
                        blockProgressFraction = snap.blockProgressFraction,
                        livePaceSecPerKm = paceSnap.smoothedPaceSecPerKm,
                        liveHrBpm = hr,
                        isHrStuck = isHrStuck,
                        currentZone = zone,
                        avgHrBpm = avgHr,
                        liveCadenceSpm = cadence,
                        totalDistanceMeters = paceSnap.cumulativeDistanceMeters,
                        totalElapsedSec = snap.totalActiveElapsedSec,
                        isPaused = snap.isPaused,
                        isVoiceMuted = isVoiceMuted,
                        targetPaceWindow = block.paceWindow,
                        targetHrCeilingBpm = resolvedHrCap,
                        targetZone = block.targetZone,
                        targetCadenceFloorSpm = block.cadenceFloorSpm ?: athleteProfile.targetCadenceFloorSpm,
                        distanceUnit = athleteProfile.distanceUnit,
                        hasGpsPermission = hasLocationPermCached,
                        isGpsLocked = isGpsLockedNow,
                        gpsAccuracyMeters = lastGpsAccuracyMeters,
                        activeAlertBanner = activeBanner,
                        activeAlertZoneColor = activeBannerZone
                    )
                )

                delay(1_000L)
            }
        }
    }

    private fun emitSignal(
        signal: dev.paceguard.shared.engine.AlertSignal,
        blockType: BlockType,
        nowMs: Long
    ) {
        activeBanner = signal.shortBanner
        activeBannerZone = when (signal.type) {
            AlertType.HR_CEILING_BREACH -> 5
            AlertType.PACE_TOO_FAST -> 4
            AlertType.PACE_TOO_SLOW -> 3
            AlertType.CADENCE_LOW -> 3
            AlertType.INTERVAL_TRANSITION -> 2
        }
        bannerClearAtMs = nowMs + 4_000L
        alertHistory += AlertEventLog(nowMs, signal.type, signal.shortBanner)
        runLogRecorder.log("SIGNAL", "type=${signal.type.name} banner=${signal.shortBanner}")
        audioHapticEngine.dispatchAlert(
            signal = signal,
            blockType = blockType,
            voiceEnabled = alertRules.voiceEnabled,
            hapticsEnabled = alertRules.hapticsEnabled,
            isVoiceMuted = isVoiceMuted
        )
    }

    private fun unregisterMeasureHr() {
        if (measureHrRegistered) {
            measureHrRegistered = false
            runCatching {
                measureClient.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, hrMeasureCallback)
            }
        }
    }

    private fun finishAndPersistRun() {
        tickerJob?.cancel()
        runCatching { locationManager.removeUpdates(gpsLocationListener) }
        runCatching { locationManager.removeUpdates(lmFusedLocationListener) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        runCatching { sensorManager.unregisterListener(this) }
        unregisterMeasureHr()
        val sm = stateMachine
        val endMs = System.currentTimeMillis()
        val finalPaceSnap = gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime())
        val totalDist = finalPaceSnap.cumulativeDistanceMeters
        val splits = sm?.finish(endMs, totalDist) ?: emptyList()

        val avgHr = if (hrHistory.isNotEmpty()) hrHistory.map { it.bpm }.average().roundToInt() else null
        val maxHr = hrHistory.maxOfOrNull { it.bpm }
        val avgCadence = if (cadenceHistory.isNotEmpty()) cadenceHistory.map { it.spm }.average().roundToInt() else null
        val durationSec = ((endMs - sessionStartMs) / 1000L).coerceAtLeast(0L)
        val rawFixesTotal = rawHwFixes + rawGmsFixes + rawLmFusedFixes

        runLogRecorder.finish(
            listOf(
                "=== SESSION END ===",
                "durationSec=$durationSec totalDistM=${"%.2f".format(Locale.US, totalDist)} splits=${splits.size} avgHr=$avgHr maxHr=$maxHr avgCad=$avgCadence",
                "gpsSummary raw(hw=$rawHwFixes,gms=$rawGmsFixes,lm=$rawLmFusedFixes,total=$rawFixesTotal) accepted=${finalPaceSnap.acceptedFixes} rejected=${finalPaceSnap.rejectedFixes}",
                "sensorSummary hrEvents=$hrEventsCount measureHrEvents=$measureHrEventsCount stepDet=$stepEventsCount stepCnt=$stepCounterDelta alerts=${alertHistory.size}"
            )
        )

        val logMeta = WearRunLogMeta(
            sessionId = sessionId,
            workoutName = workoutPlan.name,
            runMode = runMode.name,
            startedAtEpochMs = sessionStartMs,
            endedAtEpochMs = endMs,
            durationSec = durationSec,
            totalDistanceMeters = totalDist,
            rawFixesReceived = rawFixesTotal,
            acceptedFixes = finalPaceSnap.acceptedFixes,
            rejectedFixes = finalPaceSnap.rejectedFixes,
            avgHrBpm = avgHr,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            appVersion = resolveAppVersionString()
        )
        activeLogFile?.let { file ->
            runCatching { runLogStore.promoteActiveToPending(sessionId, file, logMeta) }
        }
        activeLogFile = null

        val envelope = if (runMode == RunMode.SIDECAR) {
            SessionUploadEnvelope(
                mode = RunMode.SIDECAR,
                sidecarLog = SidecarSessionLog(
                    sessionId = sessionId,
                    workoutId = workoutPlan.id,
                    workoutName = workoutPlan.name,
                    startEpochMs = sessionStartMs,
                    endEpochMs = endMs,
                    totalDistanceMeters = totalDist,
                    avgHrBpm = avgHr,
                    maxHrBpm = maxHr,
                    avgCadenceSpm = avgCadence,
                    splits = splits,
                    alerts = alertHistory.toList(),
                    hrSamples = hrHistory.toList()
                )
            )
        } else {
            SessionUploadEnvelope(
                mode = RunMode.STANDALONE,
                standaloneBundle = StandaloneSessionBundle(
                    sessionId = sessionId,
                    workoutId = workoutPlan.id,
                    workoutName = workoutPlan.name,
                    startEpochMs = sessionStartMs,
                    endEpochMs = endMs,
                    totalDistanceMeters = totalDist,
                    routePoints = routeHistory.toList(),
                    hrSamples = hrHistory.toList(),
                    speedSamples = speedHistory.toList(),
                    cadenceSamples = cadenceHistory.toList(),
                    splits = splits,
                    alerts = alertHistory.toList()
                )
            )
        }

        serviceScope.launch {
            runCatching { sessionUploader.enqueueAndUpload(sessionId, envelope) }
            runCatching { sessionUploader.uploadPendingRunLogs(isRunActive = false) }
            stateHolder.reset()
            stopSelf()
        }
    }

    private fun resolveAppVersionString(): String = runCatching {
        val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        "${pkg.versionName ?: "1.0.0"} (${PackageInfoCompat.getLongVersionCode(pkg)})"
    }.getOrDefault("1.0.0")

    private fun startForegroundWithOngoingActivity(statusText: String) {
        val launchIntent = Intent(this, WearMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PaceGuard")
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_paceguard_run)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)

        val ongoingStatus = Status.Builder()
            .addTemplate("PACEGUARD ACTIVE")
            .build()

        val ongoing = OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setAnimatedIcon(R.drawable.ic_paceguard_run)
            .setStaticIcon(R.drawable.ic_paceguard_run)
            .setTouchIntent(pendingIntent)
            .setStatus(ongoingStatus)
            .build()
        ongoing.apply(applicationContext)

        val notification: Notification = builder.build()

        var fgsType = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (WearPermissionProvider.hasAnyLocation(this)) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                (WearPermissionProvider.hasHeartRate(this) || WearPermissionProvider.hasActivityRecognition(this))
            ) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            }
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "PaceGuard Active Run",
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PaceGuard:RunEngine").apply {
                setReferenceCounted(false)
            }
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_HEART_RATE -> {
                val bpm = event.values.firstOrNull()?.roundToInt() ?: return
                if (bpm in 30..240) {
                    hrEventsCount++
                    if (hrEventsCount == 1) {
                        runLogRecorder.log("SENSOR_FIRST", "HR=$bpm bpm")
                    }
                    updateSensorHr(bpm, SystemClock.elapsedRealtime())
                }
            }
            Sensor.TYPE_STEP_COUNTER -> {
                val totalSteps = event.values.firstOrNull()?.toLong() ?: return
                if (!stepCounterFirstLogged) {
                    stepCounterFirstLogged = true
                    runLogRecorder.log("SENSOR_FIRST", "STEP_COUNTER=$totalSteps")
                }
                val baseline = stepCounterBaseline
                if (baseline == null || totalSteps < baseline) {
                    stepCounterBaseline = totalSteps
                    stepCounterDelta = 0L
                } else {
                    stepCounterDelta = totalSteps - baseline
                }
                val stepMs = if (event.timestamp > 0L) {
                    event.timestamp / 1_000_000L
                } else {
                    SystemClock.elapsedRealtime()
                }
                cadenceEstimator.onCumulativeStepCount(stepMs, totalSteps)
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                stepEventsCount++
                if (stepEventsCount == 1) {
                    runLogRecorder.log("SENSOR_FIRST", "STEP_DETECTOR triggered")
                }
                val stepMs = if (event.timestamp > 0L) {
                    event.timestamp / 1_000_000L
                } else {
                    SystemClock.elapsedRealtime()
                }
                cadenceEstimator.onStep(stepMs)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        tickerJob?.cancel()
        runCatching { locationManager.removeUpdates(gpsLocationListener) }
        runCatching { locationManager.removeUpdates(lmFusedLocationListener) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        runCatching { sensorManager.unregisterListener(this) }
        unregisterMeasureHr()
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        stateHolder.reset()
        serviceScope.cancel()
        super.onDestroy()
    }
}

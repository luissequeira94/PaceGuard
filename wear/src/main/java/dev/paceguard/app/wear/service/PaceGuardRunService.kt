package dev.paceguard.app.wear.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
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
    @Inject lateinit var json: Json

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationManager: LocationManager
    private lateinit var sensorManager: SensorManager
    private var wakeLock: PowerManager.WakeLock? = null

    private val gpsSmoother = GpsPaceSmoother(maxAccuracyMeters = 65f, maxPlausibleSpeedMps = 9.0)
    private val cadenceEstimator = RollingCadenceEstimator()
    private var stateMachine: IntervalStateMachine? = null
    private val alertEngine = AlertHysteresisEngine()
    @Volatile private var isRunPaused: Boolean = false
    @Volatile private var lastGoodHardwareGpsElapsedMs: Long = 0L
    @Volatile private var lastGoodHardwareGpsAccuracy: Float = Float.MAX_VALUE
    @Volatile private var lastValidGpsFixElapsedMs: Long = 0L
    @Volatile private var lastGpsAccuracyMeters: Float? = null
    @Volatile private var lastFedFixElapsedMs: Long = 0L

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
            handleLocationUpdate(location, fromHardwareGps = true)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (loc in result.locations.sortedBy { it.time }) {
                handleLocationUpdate(loc, fromHardwareGps = false)
            }
        }
    }

    private fun handleLocationUpdate(loc: Location, fromHardwareGps: Boolean) {
        val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val fixAgeMs = if (loc.elapsedRealtimeNanos > 0L) {
            ((nowElapsedNanos - loc.elapsedRealtimeNanos) / 1_000_000L).coerceAtLeast(0L)
        } else {
            0L
        }
        if (fixAgeMs > 30_000L) return

        val rawAccuracy = if (loc.hasAccuracy()) loc.accuracy else null
        val effectiveAccuracy = if (rawAccuracy != null && rawAccuracy > 0f) rawAccuracy else 25f

        if (fromHardwareGps) {
            if (effectiveAccuracy <= 25f) {
                lastGoodHardwareGpsElapsedMs = nowElapsedMs
                lastGoodHardwareGpsAccuracy = effectiveAccuracy
            }
        } else if (
            (nowElapsedMs - lastGoodHardwareGpsElapsedMs) < 2_500L &&
            effectiveAccuracy >= lastGoodHardwareGpsAccuracy
        ) {
            return
        }

        lastGpsAccuracyMeters = rawAccuracy ?: effectiveAccuracy
        if (effectiveAccuracy <= 65f) {
            lastValidGpsFixElapsedMs = nowElapsedMs
        }

        if (isRunPaused) return

        val fixElapsedMs = (nowElapsedMs - fixAgeMs).coerceAtLeast(1L)
        if (lastFedFixElapsedMs > 0L && (fixElapsedMs - lastFedFixElapsedMs) < 400L) {
            return
        }
        lastFedFixElapsedMs = fixElapsedMs

        val prevAccepted = gpsSmoother.currentSnapshot().acceptedFixes
        val dopplerSpeed = if (loc.hasSpeed() && loc.speed > 0.25f) loc.speed else null
        val snap = gpsSmoother.onFix(
            GpsFix(
                lat = loc.latitude,
                lon = loc.longitude,
                accuracyMeters = effectiveAccuracy,
                timestampMs = fixElapsedMs,
                speedMps = dopplerSpeed
            )
        )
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
                val snap = sm.tick(now, gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters, latestHrBpm, null).snapshot
                if (snap.isPaused) {
                    isRunPaused = false
                    gpsSmoother.clearAnchor()
                    sm.resume(now)
                } else {
                    isRunPaused = true
                    gpsSmoother.clearAnchor()
                    sm.pause(now)
                }
            }
            ACTION_SKIP_BLOCK -> {
                val sm = stateMachine ?: return START_STICKY
                val now = System.currentTimeMillis()
                val res = sm.skipToNextBlock(now, gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters)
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
        if (WearPermissionProvider.hasAnyLocation(this)) {
            if (WearPermissionProvider.hasFineLocation(this)) {
                runCatching {
                    if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                        locationManager.requestLocationUpdates(
                            LocationManager.GPS_PROVIDER,
                            1_000L,
                            0f,
                            gpsLocationListener,
                            Looper.getMainLooper()
                        )
                    }
                }
            }
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
                .setMinUpdateIntervalMillis(500L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(1_000L)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .setWaitForAccurateLocation(false)
                .build()
            runCatching {
                fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
            }
        }
        if (WearPermissionProvider.hasHeartRate(this)) {
            sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { hrSensor ->
                sensorManager.registerListener(this, hrSensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
        if (WearPermissionProvider.hasActivityRecognition(this)) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.let { stepSensor ->
                sensorManager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_FASTEST)
            }
        }
    }

    private fun startTickerLoop() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val elapsedNow = SystemClock.elapsedRealtime()
                val sm = stateMachine ?: break
                val paceSnap = gpsSmoother.currentSnapshot(elapsedNow)
                val cadence = cadenceEstimator.currentCadenceSpm(now)
                val hr = latestHrBpm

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
                    if (runMode == RunMode.STANDALONE) {
                        speedHistory += SpeedSample(now, paceSnap.smoothedSpeedMps)
                        if (cadence > 0) {
                            cadenceHistory += CadenceSample(now, cadence)
                        }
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
                        isGpsLocked = (elapsedNow - lastValidGpsFixElapsedMs) <= 15_000L && lastValidGpsFixElapsedMs > 0L,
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
        audioHapticEngine.dispatchAlert(
            signal = signal,
            blockType = blockType,
            voiceEnabled = alertRules.voiceEnabled,
            hapticsEnabled = alertRules.hapticsEnabled,
            isVoiceMuted = isVoiceMuted
        )
    }

    private fun finishAndPersistRun() {
        tickerJob?.cancel()
        runCatching { locationManager.removeUpdates(gpsLocationListener) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        val sm = stateMachine
        val endMs = System.currentTimeMillis()
        val totalDist = gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters
        val splits = sm?.finish(endMs, totalDist) ?: emptyList()

        val avgHr = if (hrHistory.isNotEmpty()) hrHistory.map { it.bpm }.average().roundToInt() else null
        val maxHr = hrHistory.maxOfOrNull { it.bpm }
        val avgCadence = if (cadenceHistory.isNotEmpty()) cadenceHistory.map { it.spm }.average().roundToInt() else null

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
            stateHolder.reset()
            stopSelf()
        }
    }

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
                    latestHrBpm = bpm
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                cadenceEstimator.onStep(System.currentTimeMillis())
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        tickerJob?.cancel()
        runCatching { locationManager.removeUpdates(gpsLocationListener) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        runCatching { sensorManager.unregisterListener(this) }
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

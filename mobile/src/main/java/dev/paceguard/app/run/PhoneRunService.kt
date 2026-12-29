package dev.paceguard.app.run

import android.Manifest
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
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.health.connect.client.records.metadata.Device
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.MainActivity
import dev.paceguard.app.R
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.health.RunDeduplicator
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.engine.AlertHysteresisEngine
import dev.paceguard.shared.engine.AlertSignal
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
import dev.paceguard.shared.model.RoutePoint
import dev.paceguard.shared.model.RunMode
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Foreground Phone Running Service for training directly on the Android phone
 * when no Wear OS watch is available.
 */
@AndroidEntryPoint
class PhoneRunService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "dev.paceguard.mobile.run.START"
        const val ACTION_PAUSE_RESUME = "dev.paceguard.mobile.run.PAUSE_RESUME"
        const val ACTION_SKIP_BLOCK = "dev.paceguard.mobile.run.SKIP_BLOCK"
        const val ACTION_TOGGLE_MUTE = "dev.paceguard.mobile.run.TOGGLE_MUTE"
        const val ACTION_STOP_AND_SAVE = "dev.paceguard.mobile.run.STOP_AND_SAVE"
        const val ACTION_DISCARD = "dev.paceguard.mobile.run.DISCARD"

        const val EXTRA_WORKOUT_ID = "extra_workout_id"
        const val EXTRA_FREE_RUN = "extra_free_run"

        private const val CHANNEL_ID = "paceguard_phone_run"
        private const val NOTIFICATION_ID = 5012
        private const val WAKE_LOCK_TIMEOUT_MS = 4 * 60 * 60 * 1000L
    }

    @Inject lateinit var stateHolder: PhoneRunStateHolder
    @Inject lateinit var workoutDao: WorkoutDao
    @Inject lateinit var runSessionDao: RunSessionDao
    @Inject lateinit var prefsRepo: AthletePreferencesRepository
    @Inject lateinit var healthConnectManager: HealthConnectManager
    @Inject lateinit var audioCoach: PhoneAudioCoach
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
    @Volatile private var lastFedProviderGroup: String? = null

    private var sessionId: String = ""
    private var sessionStartMs: Long = 0L
    private var workoutPlan: WorkoutPlan = StarterWorkouts.hrCappedEasyRun()
    private var totalStepsCount: Int = 1
    private var athleteProfile: AthleteProfile = AthleteProfile()
    private var hrZones: HeartRateZones = HeartRateZoneCalculator.calculateKarvonenZones(56, 188)
    private var alertRules: AlertRules = AlertRules()

    private var isVoiceMuted: Boolean = false
    private var activeBanner: String? = null
    private var activeBannerZone: Int = 2
    private var bannerClearAtMs: Long = 0L
    private var lastNotificationElapsedMs: Long = 0L
    private var lastNotifiedPaused: Boolean? = null
    private var lastNotifiedBlockLabel: String? = null
    private var hasLocationPermCached: Boolean = true

    private val speedHistory = mutableListOf<SpeedSample>()
    private val cadenceHistory = mutableListOf<CadenceSample>()
    private val routeHistory = mutableListOf<RoutePoint>()
    private val alertHistory = mutableListOf<AlertEventLog>()

    private val gpsLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocationUpdate(location, fromHardwareGps = true)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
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

        val providerGroup = if (fromHardwareGps) "HW_GPS" else "FUSED"
        if (lastFedProviderGroup != null && lastFedProviderGroup != providerGroup) {
            gpsSmoother.clearAnchor()
        }
        lastFedProviderGroup = providerGroup

        val prevAccepted = gpsSmoother.currentSnapshot().acceptedFixes
        val dopplerSpeed = if (loc.hasSpeed() && loc.speed >= 0f) loc.speed else null
        val snap = gpsSmoother.onFix(
            GpsFix(
                lat = loc.latitude,
                lon = loc.longitude,
                accuracyMeters = effectiveAccuracy,
                timestampMs = fixElapsedMs,
                speedMps = dopplerSpeed
            )
        )
        if (snap.acceptedFixes > prevAccepted) {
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
        audioCoach.initialize()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val workoutId = intent.getStringExtra(EXTRA_WORKOUT_ID)
                val isFreeRun = intent.getBooleanExtra(EXTRA_FREE_RUN, false)
                startRunSession(workoutId = workoutId, isFreeRun = isFreeRun)
            }
            ACTION_PAUSE_RESUME -> {
                val sm = stateMachine ?: return START_STICKY
                val now = System.currentTimeMillis()
                val snap = sm.tick(now, gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters, null, null).snapshot
                if (snap.isPaused) {
                    isRunPaused = false
                    lastFedProviderGroup = null
                    gpsSmoother.clearAnchor()
                    sm.resume(now)
                } else {
                    isRunPaused = true
                    lastFedProviderGroup = null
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
            ACTION_DISCARD -> {
                discardAndStop()
            }
        }
        return START_STICKY
    }

    private fun startRunSession(workoutId: String?, isFreeRun: Boolean) {
        if (stateHolder.state.value.isActive) return

        startForegroundNotification("Starting Phone Run...")
        acquireWakeLock()

        serviceScope.launch {
            athleteProfile = prefsRepo.getProfile()
            hrZones = prefsRepo.getZones()
            alertRules = prefsRepo.getAlertRules()
            alertEngine.updateRules(alertRules)
            alertEngine.resetBlockState(clearCooldowns = true)

            workoutPlan = when {
                isFreeRun -> WorkoutFlattener.freeHrCappedPlan(hrZones.z2.maxBpm)
                workoutId != null -> {
                    val entity = workoutDao.getById(workoutId)
                    entity?.let { runCatching { json.decodeFromString<WorkoutPlan>(it.planJson) }.getOrNull() }
                        ?: StarterWorkouts.defaultTemplates().firstOrNull { it.id == workoutId }
                        ?: StarterWorkouts.hrCappedEasyRun()
                }
                else -> StarterWorkouts.hrCappedEasyRun()
            }
            totalStepsCount = WorkoutFlattener.flatten(workoutPlan).size.coerceAtLeast(1)

            sessionId = UUID.randomUUID().toString()
            sessionStartMs = System.currentTimeMillis()
            isVoiceMuted = false
            activeBanner = null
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
            lastNotificationElapsedMs = 0L
            lastNotifiedPaused = null
            lastNotifiedBlockLabel = null
            hasLocationPermCached = hasAnyLocation()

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

    private fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasAnyLocation(): Boolean =
        hasFineLocation() ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasActivityRecognition(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    @SuppressLint("MissingPermission")
    private fun registerSensors() {
        if (hasAnyLocation()) {
            if (hasFineLocation()) {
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
                .setMinUpdateIntervalMillis(1_000L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(1_000L)
                .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
                .setWaitForAccurateLocation(false)
                .build()
            runCatching {
                fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
            }
        }
        if (hasActivityRecognition()) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.let { stepSensor ->
                sensorManager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL, 1_500_000)
            }
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let { stepCounterSensor ->
                sensorManager.registerListener(this, stepCounterSensor, SensorManager.SENSOR_DELAY_NORMAL, 0)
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
                val cadence = cadenceEstimator.currentCadenceSpm(elapsedNow)

                val tickResult = sm.tick(
                    nowMs = now,
                    cumulativeDistanceMeters = paceSnap.cumulativeDistanceMeters,
                    currentHrBpm = null,
                    currentCadenceSpm = cadence
                )
                val snap = tickResult.snapshot

                if (!snap.isPaused) {
                    speedHistory += SpeedSample(now, paceSnap.smoothedSpeedMps)
                    if (cadence >= AlertHysteresisEngine.MIN_PLAUSIBLE_RUNNING_CADENCE_SPM) {
                        cadenceHistory += CadenceSample(now, cadence)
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
                        currentHrBpm = null,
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

                val block = snap.activeStep.block
                val uiState = PhoneRunUiState(
                    isActive = true,
                    workoutId = workoutPlan.id,
                    workoutName = workoutPlan.name,
                    workoutDescription = workoutPlan.description,
                    blockLabel = snap.activeStep.repeatLabel ?: block.label,
                    blockType = block.type,
                    nextBlockLabel = snap.nextStep?.let { it.repeatLabel ?: it.block.label },
                    currentStepNumber = snap.activeStep.index + 1,
                    totalSteps = totalStepsCount,
                    isTimedBlock = snap.blockRemainingSec != null,
                    blockRemainingSec = snap.blockRemainingSec,
                    blockRemainingMeters = snap.blockRemainingMeters,
                    blockProgressFraction = snap.blockProgressFraction,
                    livePaceSecPerKm = paceSnap.smoothedPaceSecPerKm,
                    liveCadenceSpm = cadence,
                    totalDistanceMeters = paceSnap.cumulativeDistanceMeters,
                    totalElapsedSec = snap.totalActiveElapsedSec,
                    isPaused = snap.isPaused,
                    isVoiceMuted = isVoiceMuted,
                    targetPaceWindow = block.paceWindow,
                    targetCadenceFloorSpm = block.cadenceFloorSpm ?: athleteProfile.targetCadenceFloorSpm,
                    distanceUnit = athleteProfile.distanceUnit,
                    hasGpsPermission = hasLocationPermCached,
                    isGpsLocked = (elapsedNow - lastValidGpsFixElapsedMs) <= 15_000L && lastValidGpsFixElapsedMs > 0L,
                    gpsAccuracyMeters = lastGpsAccuracyMeters,
                    activeAlertBanner = activeBanner,
                    activeAlertZoneColor = activeBannerZone
                )
                stateHolder.update(uiState)
                val shouldNotify = (elapsedNow - lastNotificationElapsedMs) >= 5_000L ||
                    lastNotifiedPaused != uiState.isPaused ||
                    lastNotifiedBlockLabel != uiState.blockLabel
                if (shouldNotify) {
                    lastNotificationElapsedMs = elapsedNow
                    lastNotifiedPaused = uiState.isPaused
                    lastNotifiedBlockLabel = uiState.blockLabel
                    updateNotification(uiState)
                }

                delay(1_000L)
            }
        }
    }

    private fun emitSignal(
        signal: AlertSignal,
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
        audioCoach.dispatchAlert(
            signal = signal,
            blockType = blockType,
            voiceEnabled = alertRules.voiceEnabled,
            hapticsEnabled = alertRules.hapticsEnabled,
            isVoiceMuted = isVoiceMuted
        )
    }

    private fun finishAndPersistRun() {
        tickerJob?.cancel()
        unregisterSensors()
        val sm = stateMachine
        stateMachine = null
        val endMs = System.currentTimeMillis()
        val totalDist = gpsSmoother.currentSnapshot(SystemClock.elapsedRealtime()).cumulativeDistanceMeters
        val splits = sm?.finish(endMs, totalDist) ?: emptyList()
        val activeSec = splits.sumOf { ((it.endEpochMs - it.startEpochMs) / 1000L).coerceAtLeast(0L) }
            .takeIf { it > 0L } ?: ((endMs - sessionStartMs) / 1000L).coerceAtLeast(1L)

        val avgCadence = if (cadenceHistory.isNotEmpty()) cadenceHistory.map { it.spm }.average().roundToInt() else null
        val avgSpeedMps = totalDist / activeSec.toDouble().coerceAtLeast(1.0)
        val avgPace = RunningAnalyticsMath.speedToSecPerKm(avgSpeedMps)
        val stride = if (avgSpeedMps > 0.0 && avgCadence != null) {
            RunningAnalyticsMath.estimateStrideLengthMeters(avgSpeedMps, avgCadence.toDouble())
        } else null

        val bundle = StandaloneSessionBundle(
            sessionId = sessionId,
            workoutId = workoutPlan.id,
            workoutName = workoutPlan.name,
            startEpochMs = sessionStartMs,
            endEpochMs = endMs,
            totalDistanceMeters = totalDist,
            routePoints = routeHistory.toList(),
            hrSamples = emptyList(),
            speedSamples = speedHistory.toList(),
            cadenceSamples = cadenceHistory.toList(),
            splits = splits,
            alerts = alertHistory.toList()
        )

        serviceScope.launch {
            val hcId = runCatching {
                healthConnectManager.writeStandaloneSession(bundle, deviceType = Device.TYPE_PHONE).getOrNull()
            }.getOrNull()

            val incoming = RunSessionEntity(
                id = "phone_${bundle.sessionId}",
                healthConnectId = hcId,
                sidecarSessionId = bundle.sessionId,
                sourceAppLabel = "Via PaceGuard Phone",
                runMode = RunMode.STANDALONE.name,
                workoutName = bundle.workoutName,
                startEpochMs = bundle.startEpochMs,
                endEpochMs = bundle.endEpochMs,
                distanceMeters = bundle.totalDistanceMeters,
                avgPaceSecPerKm = avgPace,
                avgHrBpm = null,
                maxHrBpm = null,
                avgCadenceSpm = avgCadence,
                efficiencyFactor = null,
                cardiacDriftPct = null,
                estimatedStrideMeters = stride,
                zoneSlicesJson = "[]",
                hrSeriesJson = "[]",
                speedSeriesJson = json.encodeToString(bundle.speedSamples),
                splitsJson = json.encodeToString(bundle.splits),
                alertsJson = json.encodeToString(bundle.alerts),
                isSyncedToHealthConnect = hcId != null,
                activeDurationSec = activeSec,
                sourcePackage = packageName,
                linkedHcIdsCsv = hcId.orEmpty()
            )
            val existingMatch = runSessionDao.getAll().firstOrNull {
                RunDeduplicator.isSamePhysicalRun(it, incoming)
            }
            val finalEntity = if (existingMatch != null) {
                RunDeduplicator.mergeDuplicates(existingMatch, incoming)
            } else {
                incoming
            }
            runSessionDao.upsert(finalEntity)
            PaceGuardWidgetUpdater.requestRefreshAsync(applicationContext)
            stateHolder.markFinished(finalEntity.id)
            releaseWakeLock()
            stopSelf()
        }
    }

    private fun discardAndStop() {
        tickerJob?.cancel()
        unregisterSensors()
        stateMachine = null
        stateHolder.reset()
        releaseWakeLock()
        stopSelf()
    }

    private fun buildNotification(statusText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_TAB, "phone_run")
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            501,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PaceGuard Phone Run")
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_phone_run_notif)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun startForegroundNotification(statusText: String) {
        val notification = buildNotification(statusText)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasAnyLocation()) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotification(state: PhoneRunUiState) {
        val distStr = RunningAnalyticsMath.formatDistance(state.totalDistanceMeters, state.distanceUnit)
        val distUnit = RunningAnalyticsMath.unitLabel(state.distanceUnit)
        val paceStr = RunningAnalyticsMath.formatPace(state.livePaceSecPerKm, state.distanceUnit)
        val elapsedStr = RunningAnalyticsMath.formatDuration(state.totalElapsedSec)
        val summary = "${state.blockLabel} • $elapsedStr • $distStr $distUnit • $paceStr"
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIFICATION_ID, buildNotification(summary))
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "PaceGuard Phone Run",
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PaceGuard:PhoneRunEngine").apply {
                setReferenceCounted(false)
            }
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun unregisterSensors() {
        runCatching { locationManager.removeUpdates(gpsLocationListener) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        runCatching { sensorManager.unregisterListener(this) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val stepMs = if (event.timestamp > 0L) {
            event.timestamp / 1_000_000L
        } else {
            SystemClock.elapsedRealtime()
        }
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val totalSteps = event.values.firstOrNull()?.toLong() ?: return
                cadenceEstimator.onCumulativeStepCount(stepMs, totalSteps)
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                cadenceEstimator.onStep(stepMs)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        tickerJob?.cancel()
        unregisterSensors()
        releaseWakeLock()
        stateHolder.reset()
        serviceScope.cancel()
        super.onDestroy()
    }
}

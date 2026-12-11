package dev.paceguard.app.wearsync

import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.data.local.PendingSidecarLogDao
import dev.paceguard.app.data.local.PendingSidecarLogEntity
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.health.RunDeduplicator
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.RunMode
import dev.paceguard.shared.model.SessionUploadEnvelope
import dev.paceguard.shared.model.SidecarSessionLog
import dev.paceguard.shared.model.StandaloneSessionBundle
import dev.paceguard.shared.model.WearRunLogMeta
import dev.paceguard.shared.sync.DataLayerPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class MobileWearableListenerService : WearableListenerService() {

    @Inject lateinit var watchSyncRepository: WatchSyncRepository
    @Inject lateinit var wearRunLogRepository: WearRunLogRepository
    @Inject lateinit var pendingSidecarLogDao: PendingSidecarLogDao
    @Inject lateinit var runSessionDao: RunSessionDao
    @Inject lateinit var healthConnectManager: HealthConnectManager
    @Inject lateinit var prefsRepo: AthletePreferencesRepository
    @Inject lateinit var json: Json

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            DataLayerPaths.PATH_SYNC_ACK -> {
                serviceScope.launch {
                    watchSyncRepository.markSyncedAck(System.currentTimeMillis())
                }
            }
            DataLayerPaths.PATH_PONG -> {
                serviceScope.launch {
                    watchSyncRepository.markPongReceived()
                }
            }
        }
    }

    private data class IncomingRunLogAsset(
        val sessionId: String,
        val asset: Asset,
        val metaJson: String?,
        val nodeId: String
    )

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val assetsToProcess = mutableListOf<Triple<String, Asset, String>>()
        val runLogsToProcess = mutableListOf<IncomingRunLogAsset>()
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED) {
                val path = event.dataItem.uri.path ?: continue
                if (path.startsWith(DataLayerPaths.PATH_SESSION_UPLOAD_PREFIX)) {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    val asset = dataMap.getAsset(DataLayerPaths.KEY_SESSION_ASSET) ?: continue
                    val sessionId = dataMap.getString(DataLayerPaths.KEY_SESSION_ID)
                        ?: path.removePrefix(DataLayerPaths.PATH_SESSION_UPLOAD_PREFIX)
                    val nodeId = event.dataItem.uri.host ?: ""
                    assetsToProcess += Triple(sessionId, asset, nodeId)
                } else if (path.startsWith(DataLayerPaths.PATH_RUN_LOG_UPLOAD_PREFIX)) {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    val asset = dataMap.getAsset(DataLayerPaths.KEY_LOG_ASSET) ?: continue
                    val sessionId = dataMap.getString(DataLayerPaths.KEY_LOG_ID)
                        ?: path.removePrefix(DataLayerPaths.PATH_RUN_LOG_UPLOAD_PREFIX)
                    val metaJson = dataMap.getString(DataLayerPaths.KEY_LOG_META_JSON)
                    val nodeId = event.dataItem.uri.host ?: ""
                    runLogsToProcess += IncomingRunLogAsset(sessionId, asset, metaJson, nodeId)
                }
            }
        }

        if (assetsToProcess.isNotEmpty() || runLogsToProcess.isNotEmpty()) {
            serviceScope.launch {
                for ((sessionId, asset, sourceNodeId) in assetsToProcess) {
                    processUploadedSession(sessionId, asset, sourceNodeId)
                }
                for (logItem in runLogsToProcess) {
                    processUploadedRunLog(logItem)
                }
            }
        }
    }

    private suspend fun processUploadedRunLog(item: IncomingRunLogAsset) {
        runCatching {
            val fdResp = Wearable.getDataClient(this).getFdForAsset(item.asset).await()
            val bytes = fdResp.inputStream.use { GZIPInputStream(it).readBytes() }
            val text = bytes.decodeToString()
            val now = System.currentTimeMillis()
            val meta = item.metaJson?.let { raw ->
                runCatching { json.decodeFromString<WearRunLogMeta>(raw) }.getOrNull()
            } ?: WearRunLogMeta(
                sessionId = item.sessionId,
                workoutName = "Watch Run Log",
                runMode = "UNKNOWN",
                startedAtEpochMs = now,
                endedAtEpochMs = now,
                durationSec = 0L,
                totalDistanceMeters = 0.0,
                rawFixesReceived = 0,
                acceptedFixes = 0,
                rejectedFixes = 0
            )
            wearRunLogRepository.saveLog(meta, text)

            if (item.nodeId.isNotBlank()) {
                Wearable.getMessageClient(this)
                    .sendMessage(item.nodeId, "${DataLayerPaths.PATH_RUN_LOG_ACK_PREFIX}${item.sessionId}", byteArrayOf())
                    .await()
            } else {
                val nodes = Wearable.getNodeClient(this).connectedNodes.await()
                nodes.forEach { n ->
                    Wearable.getMessageClient(this)
                        .sendMessage(n.id, "${DataLayerPaths.PATH_RUN_LOG_ACK_PREFIX}${item.sessionId}", byteArrayOf())
                        .await()
                }
            }
        }
    }

    private suspend fun processUploadedSession(sessionId: String, asset: Asset, sourceNodeId: String) {
        runCatching {
            val fdResp = Wearable.getDataClient(this).getFdForAsset(asset).await()
            val bytes = fdResp.inputStream.use { GZIPInputStream(it).readBytes() }
            val envelope = json.decodeFromString<SessionUploadEnvelope>(bytes.decodeToString())

            when (envelope.mode) {
                RunMode.SIDECAR -> {
                    val log = envelope.sidecarLog ?: return@runCatching
                    persistAndMergeSidecar(log)
                }
                RunMode.STANDALONE -> {
                    val bundle = envelope.standaloneBundle ?: return@runCatching
                    persistAndWriteStandalone(bundle)
                }
            }

            if (sourceNodeId.isNotBlank()) {
                Wearable.getMessageClient(this)
                    .sendMessage(sourceNodeId, "${DataLayerPaths.PATH_SESSION_ACK_PREFIX}$sessionId", byteArrayOf())
                    .await()
            } else {
                val nodes = Wearable.getNodeClient(this).connectedNodes.await()
                nodes.forEach { n ->
                    Wearable.getMessageClient(this)
                        .sendMessage(n.id, "${DataLayerPaths.PATH_SESSION_ACK_PREFIX}$sessionId", byteArrayOf())
                        .await()
                }
            }
        }
    }

    private suspend fun persistAndMergeSidecar(log: SidecarSessionLog) {
        pendingSidecarLogDao.upsert(
            PendingSidecarLogEntity(
                sessionId = log.sessionId,
                startEpochMs = log.startEpochMs,
                endEpochMs = log.endEpochMs,
                logJson = json.encodeToString(log)
            )
        )
        val merged = healthConnectManager.runPendingSidecarMergePass()
        if (merged == 0) {
            // Also try incremental HC sync in case OHealth just pushed
            runCatching { healthConnectManager.syncIncremental() }
        }
        PaceGuardWidgetUpdater.requestRefreshAsync(applicationContext)
    }

    private suspend fun persistAndWriteStandalone(bundle: StandaloneSessionBundle) {
        val durationSec = ((bundle.endEpochMs - bundle.startEpochMs) / 1000.0).coerceAtLeast(1.0)
        val avgSpeedMps = bundle.totalDistanceMeters / durationSec
        val avgPace = RunningAnalyticsMath.speedToSecPerKm(avgSpeedMps)
        val avgHr = if (bundle.hrSamples.isNotEmpty()) bundle.hrSamples.map { it.bpm }.average().roundToInt() else null
        val maxHr = bundle.hrSamples.maxOfOrNull { it.bpm }
        val avgCad = if (bundle.cadenceSamples.isNotEmpty()) bundle.cadenceSamples.map { it.spm }.average().roundToInt() else null
        val ef = if (avgSpeedMps > 0 && avgHr != null) {
            RunningAnalyticsMath.computeEfficiencyFactor(avgSpeedMps * 60.0, avgHr.toDouble())
        } else null
        val stride = if (avgSpeedMps > 0 && avgCad != null) {
            RunningAnalyticsMath.estimateStrideLengthMeters(avgSpeedMps, avgCad.toDouble())
        } else null
        val zones = prefsRepo.getZones()
        val zoneSlices = RunningAnalyticsMath.computeHrZoneDistribution(bundle.hrSamples, zones, bundle.endEpochMs)

        val hcResult = healthConnectManager.writeStandaloneSession(bundle)
        val hcId = hcResult.getOrNull()
        val activeSec = ((bundle.endEpochMs - bundle.startEpochMs) / 1000L).coerceAtLeast(1L)

        val incoming = RunSessionEntity(
            id = "standalone_${bundle.sessionId}",
            healthConnectId = hcId,
            sidecarSessionId = bundle.sessionId,
            sourceAppLabel = "Via PaceGuard",
            runMode = RunMode.STANDALONE.name,
            workoutName = bundle.workoutName,
            startEpochMs = bundle.startEpochMs,
            endEpochMs = bundle.endEpochMs,
            distanceMeters = bundle.totalDistanceMeters,
            avgPaceSecPerKm = avgPace,
            avgHrBpm = avgHr,
            maxHrBpm = maxHr,
            avgCadenceSpm = avgCad,
            efficiencyFactor = ef,
            cardiacDriftPct = null,
            estimatedStrideMeters = stride,
            zoneSlicesJson = json.encodeToString(zoneSlices),
            hrSeriesJson = json.encodeToString(bundle.hrSamples),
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
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}

package dev.paceguard.app.wear.sync

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.wear.data.PendingUploadDao
import dev.paceguard.app.wear.data.SyncedWorkoutDao
import dev.paceguard.app.wear.data.SyncedWorkoutEntity
import dev.paceguard.app.wear.data.WearConfigDao
import dev.paceguard.app.wear.data.WearConfigEntity
import dev.paceguard.app.wear.service.ActiveRunStateHolder
import dev.paceguard.shared.engine.HeartRateZoneCalculator
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.AthleteSyncPayload
import dev.paceguard.shared.model.WorkoutSyncPayload
import dev.paceguard.shared.sync.DataLayerPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

@AndroidEntryPoint
class WearDataListenerService : WearableListenerService() {

    @Inject lateinit var syncedWorkoutDao: SyncedWorkoutDao
    @Inject lateinit var wearConfigDao: WearConfigDao
    @Inject lateinit var pendingUploadDao: PendingUploadDao
    @Inject lateinit var sessionUploader: WearSessionUploader
    @Inject lateinit var activeRunStateHolder: ActiveRunStateHolder
    @Inject lateinit var json: Json

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val path = messageEvent.path
        when {
            path == DataLayerPaths.PATH_PING -> {
                scope.launch {
                    runCatching {
                        Wearable.getMessageClient(this@WearDataListenerService)
                            .sendMessage(messageEvent.sourceNodeId, DataLayerPaths.PATH_PONG, byteArrayOf())
                            .await()
                    }
                    sessionUploader.uploadPendingRunLogs(isRunActive = activeRunStateHolder.state.value.isActive)
                }
            }
            path.startsWith(DataLayerPaths.PATH_SESSION_ACK_PREFIX) -> {
                val sessionId = path.removePrefix(DataLayerPaths.PATH_SESSION_ACK_PREFIX)
                scope.launch {
                    pendingUploadDao.markUploaded(sessionId)
                }
            }
            path.startsWith(DataLayerPaths.PATH_RUN_LOG_ACK_PREFIX) -> {
                val sessionId = path.removePrefix(DataLayerPaths.PATH_RUN_LOG_ACK_PREFIX)
                scope.launch {
                    sessionUploader.onRunLogAcked(sessionId)
                }
            }
            path == DataLayerPaths.PATH_REQUEST_LOG_SYNC -> {
                scope.launch {
                    sessionUploader.retryPendingUploads(isRunActive = activeRunStateHolder.state.value.isActive)
                }
            }
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val profilePayloads = mutableListOf<Pair<String, String>>()
        val workoutPayloads = mutableListOf<Pair<String, String>>()

        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED) {
                val path = event.dataItem.uri.path ?: continue
                val map = DataMapItem.fromDataItem(event.dataItem).dataMap
                val payloadJson = map.getString(DataLayerPaths.KEY_PAYLOAD_JSON) ?: continue
                val nodeId = event.dataItem.uri.host ?: ""
                when (path) {
                    DataLayerPaths.PATH_ATHLETE_PROFILE -> profilePayloads += payloadJson to nodeId
                    DataLayerPaths.PATH_WORKOUTS -> workoutPayloads += payloadJson to nodeId
                }
            }
        }

        if (profilePayloads.isNotEmpty() || workoutPayloads.isNotEmpty()) {
            scope.launch {
                profilePayloads.forEach { (raw, nodeId) ->
                    handleAthleteSync(raw)
                    sendSyncAck(nodeId)
                }
                workoutPayloads.forEach { (raw, nodeId) ->
                    handleWorkoutsSync(raw)
                    sendSyncAck(nodeId)
                }
                sessionUploader.uploadPendingRunLogs(isRunActive = activeRunStateHolder.state.value.isActive)
            }
        }
    }

    private suspend fun handleAthleteSync(rawJson: String) {
        val payload = runCatching { json.decodeFromString<AthleteSyncPayload>(rawJson) }.getOrNull() ?: return
        val existing = wearConfigDao.get()
        wearConfigDao.upsert(
            WearConfigEntity(
                id = 1,
                profileJson = json.encodeToString(payload.profile),
                zonesJson = json.encodeToString(payload.zones),
                alertRulesJson = json.encodeToString(payload.alertRules),
                lastSyncedEpochMs = payload.syncedAtEpochMs,
                selectedRunMode = existing?.selectedRunMode ?: dev.paceguard.shared.model.RunMode.SIDECAR.name
            )
        )
    }

    private suspend fun handleWorkoutsSync(rawJson: String) {
        val payload = runCatching { json.decodeFromString<WorkoutSyncPayload>(rawJson) }.getOrNull() ?: return
        val entities = payload.workouts.map { w ->
            SyncedWorkoutEntity(
                id = w.id,
                name = w.name,
                planJson = json.encodeToString(w),
                updatedAtEpochMs = w.updatedAtEpochMs
            )
        }
        syncedWorkoutDao.replaceAll(entities)

        // Ensure a config row exists so lastSyncedEpochMs reflects sync time
        val existing = wearConfigDao.get()
        if (existing == null) {
            val defaultProfile = AthleteProfile()
            val defaultZones = HeartRateZoneCalculator.calculateKarvonenZones(defaultProfile.restingHr, defaultProfile.maxHr)
            wearConfigDao.upsert(
                WearConfigEntity(
                    id = 1,
                    profileJson = json.encodeToString(defaultProfile),
                    zonesJson = json.encodeToString(defaultZones),
                    alertRulesJson = json.encodeToString(AlertRules()),
                    lastSyncedEpochMs = payload.syncedAtEpochMs
                )
            )
        } else {
            wearConfigDao.upsert(existing.copy(lastSyncedEpochMs = payload.syncedAtEpochMs))
        }
    }

    private suspend fun sendSyncAck(nodeId: String) {
        runCatching {
            val msgClient = Wearable.getMessageClient(this)
            if (nodeId.isNotBlank()) {
                msgClient.sendMessage(nodeId, DataLayerPaths.PATH_SYNC_ACK, byteArrayOf()).await()
            } else {
                val nodes = Wearable.getNodeClient(this).connectedNodes.await()
                nodes.forEach { n ->
                    msgClient.sendMessage(n.id, DataLayerPaths.PATH_SYNC_ACK, byteArrayOf()).await()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}

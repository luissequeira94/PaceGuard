package dev.paceguard.app.wearsync

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.shared.model.AlertRules
import dev.paceguard.shared.model.AthleteProfile
import dev.paceguard.shared.model.AthleteSyncPayload
import dev.paceguard.shared.model.HeartRateZones
import dev.paceguard.shared.model.WorkoutPlan
import dev.paceguard.shared.model.WorkoutSyncPayload
import dev.paceguard.shared.sync.DataLayerPaths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class WatchSyncStatus(
    val isConnected: Boolean = false,
    val connectedNodeName: String? = null,
    val lastSyncedEpochMs: Long = 0L,
    val badgeText: String = "WATCH OFFLINE"
)

@Singleton
class WatchSyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepo: AthletePreferencesRepository,
    private val json: Json
) {
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }

    private val _status = MutableStateFlow(WatchSyncStatus())
    val status: StateFlow<WatchSyncStatus> = _status.asStateFlow()

    suspend fun refreshConnection(): WatchSyncStatus {
        val syncedAt = prefsRepo.lastWatchSyncMsFlow.first()
        val nodes = runCatching { nodeClient.connectedNodes.await() }.getOrDefault(emptyList())
        val firstNode = nodes.firstOrNull()

        if (firstNode != null) {
            runCatching {
                messageClient.sendMessage(firstNode.id, DataLayerPaths.PATH_PING, byteArrayOf()).await()
                messageClient.sendMessage(firstNode.id, DataLayerPaths.PATH_REQUEST_LOG_SYNC, byteArrayOf()).await()
            }
        }

        val currentLastSync = _status.value.lastSyncedEpochMs.coerceAtLeast(syncedAt)
        val badge = computeBadge(firstNode != null, currentLastSync)
        val updated = WatchSyncStatus(
            isConnected = firstNode != null,
            connectedNodeName = firstNode?.displayName,
            lastSyncedEpochMs = currentLastSync,
            badgeText = badge
        )
        _status.value = updated
        return updated
    }

    suspend fun markSyncedAck(epochMs: Long) {
        prefsRepo.setLastWatchSyncMs(epochMs)
        val curr = _status.value
        _status.value = curr.copy(
            isConnected = true,
            lastSyncedEpochMs = epochMs,
            badgeText = computeBadge(true, epochMs)
        )
    }

    suspend fun markPongReceived() {
        val curr = _status.value
        _status.value = curr.copy(
            isConnected = true,
            badgeText = computeBadge(true, curr.lastSyncedEpochMs)
        )
    }

    suspend fun pushAllToWatch(
        profile: AthleteProfile,
        zones: HeartRateZones,
        rules: AlertRules,
        workouts: List<WorkoutPlan>
    ): Result<WatchSyncStatus> = runCatching {
        val now = System.currentTimeMillis()
        val athletePayload = AthleteSyncPayload(
            profile = profile,
            zones = zones,
            alertRules = rules,
            syncedAtEpochMs = now
        )
        val workoutsPayload = WorkoutSyncPayload(
            workouts = workouts,
            syncedAtEpochMs = now
        )

        val athleteReq = PutDataMapRequest.create(DataLayerPaths.PATH_ATHLETE_PROFILE).apply {
            dataMap.putString(DataLayerPaths.KEY_PAYLOAD_JSON, json.encodeToString(athletePayload))
            dataMap.putLong(DataLayerPaths.KEY_UPDATED_AT, now)
        }.asPutDataRequest().setUrgent()

        val workoutsReq = PutDataMapRequest.create(DataLayerPaths.PATH_WORKOUTS).apply {
            dataMap.putString(DataLayerPaths.KEY_PAYLOAD_JSON, json.encodeToString(workoutsPayload))
            dataMap.putLong(DataLayerPaths.KEY_UPDATED_AT, now)
        }.asPutDataRequest().setUrgent()

        dataClient.putDataItem(athleteReq).await()
        dataClient.putDataItem(workoutsReq).await()

        val nodes = runCatching { nodeClient.connectedNodes.await() }.getOrDefault(emptyList())
        val isConnected = nodes.isNotEmpty()
        if (isConnected) {
            prefsRepo.setLastWatchSyncMs(now)
            requestWatchLogSync()
        }
        val updated = WatchSyncStatus(
            isConnected = isConnected,
            connectedNodeName = nodes.firstOrNull()?.displayName,
            lastSyncedEpochMs = if (isConnected) now else _status.value.lastSyncedEpochMs,
            badgeText = computeBadge(isConnected, if (isConnected) now else _status.value.lastSyncedEpochMs)
        )
        _status.value = updated
        updated
    }

    suspend fun requestWatchLogSync(): Boolean {
        val nodes = runCatching { nodeClient.connectedNodes.await() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) return false
        var sent = false
        nodes.forEach { n ->
            runCatching {
                messageClient.sendMessage(n.id, DataLayerPaths.PATH_REQUEST_LOG_SYNC, byteArrayOf()).await()
                sent = true
            }
        }
        return sent
    }

    private fun computeBadge(connected: Boolean, lastSyncedEpochMs: Long): String {
        if (!connected) return "WATCH OFFLINE"
        if (lastSyncedEpochMs <= 0L) return "WATCH CONNECTED"
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return "SYNCED ${fmt.format(Date(lastSyncedEpochMs))}"
    }
}

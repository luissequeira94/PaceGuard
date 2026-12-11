package dev.paceguard.app.wear.sync

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.app.wear.data.PendingUploadDao
import dev.paceguard.app.wear.data.PendingUploadEntity
import dev.paceguard.app.wear.service.WearRunLogStore
import dev.paceguard.shared.model.SessionUploadEnvelope
import dev.paceguard.shared.sync.DataLayerPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WearSessionUploader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pendingUploadDao: PendingUploadDao,
    private val runLogStore: WearRunLogStore,
    private val json: Json
) {
    private val dataClient by lazy { Wearable.getDataClient(context) }

    val pendingRunLogCount: StateFlow<Int>
        get() = runLogStore.pendingCount

    suspend fun enqueueAndUpload(sessionId: String, envelope: SessionUploadEnvelope) {
        withContext(Dispatchers.IO) {
            val rawJson = json.encodeToString(envelope)
            val entity = PendingUploadEntity(
                sessionId = sessionId,
                runMode = envelope.mode.name,
                envelopeJson = rawJson,
                createdAtEpochMs = System.currentTimeMillis(),
                isUploaded = false
            )
            pendingUploadDao.upsert(entity)
            uploadEntity(entity)
        }
    }

    suspend fun retryPendingUploads(isRunActive: Boolean = false) {
        withContext(Dispatchers.IO) {
            val pending = pendingUploadDao.getPending()
            for (item in pending) {
                uploadEntity(item)
            }
        }
        uploadPendingRunLogs(isRunActive = isRunActive)
    }

    suspend fun uploadPendingRunLogs(isRunActive: Boolean = false) {
        withContext(Dispatchers.IO) {
            if (!isRunActive) {
                runLogStore.promoteOrphanedActiveLogs()
            }
            val pendingLogs = runLogStore.listPending()
            for ((meta, logFile) in pendingLogs) {
                uploadLogFile(meta.sessionId, json.encodeToString(meta), logFile)
            }
        }
    }

    suspend fun onRunLogAcked(sessionId: String) {
        withContext(Dispatchers.IO) {
            runLogStore.deletePending(sessionId)
            runCatching {
                val uri = Uri.Builder()
                    .scheme("wear")
                    .path("${DataLayerPaths.PATH_RUN_LOG_UPLOAD_PREFIX}$sessionId")
                    .build()
                dataClient.deleteDataItems(uri, DataClient.FILTER_PREFIX).await()
            }
        }
    }

    private suspend fun uploadLogFile(sessionId: String, metaJson: String, logFile: File) {
        runCatching {
            val rawBytes = logFile.readBytes()
            val gzipped = ByteArrayOutputStream().use { baos ->
                GZIPOutputStream(baos).use { gz ->
                    gz.write(rawBytes)
                }
                baos.toByteArray()
            }
            val asset = Asset.createFromBytes(gzipped)
            val request = PutDataMapRequest.create(
                "${DataLayerPaths.PATH_RUN_LOG_UPLOAD_PREFIX}$sessionId"
            ).apply {
                dataMap.putAsset(DataLayerPaths.KEY_LOG_ASSET, asset)
                dataMap.putString(DataLayerPaths.KEY_LOG_ID, sessionId)
                dataMap.putString(DataLayerPaths.KEY_LOG_META_JSON, metaJson)
                dataMap.putLong(DataLayerPaths.KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()

            dataClient.putDataItem(request).await()
        }
    }

    private suspend fun uploadEntity(entity: PendingUploadEntity) {
        runCatching {
            val gzipped = ByteArrayOutputStream().use { baos ->
                GZIPOutputStream(baos).use { gz ->
                    gz.write(entity.envelopeJson.toByteArray(Charsets.UTF_8))
                }
                baos.toByteArray()
            }
            val asset = Asset.createFromBytes(gzipped)
            val request = PutDataMapRequest.create(
                "${DataLayerPaths.PATH_SESSION_UPLOAD_PREFIX}${entity.sessionId}"
            ).apply {
                dataMap.putAsset(DataLayerPaths.KEY_SESSION_ASSET, asset)
                dataMap.putString(DataLayerPaths.KEY_SESSION_ID, entity.sessionId)
                dataMap.putLong(DataLayerPaths.KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()

            dataClient.putDataItem(request).await()
        }
    }
}

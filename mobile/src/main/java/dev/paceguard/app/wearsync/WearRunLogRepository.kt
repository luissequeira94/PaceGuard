package dev.paceguard.app.wearsync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.shared.model.WearRunLogMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class SyncedWearRunLog(
    val meta: WearRunLogMeta,
    val sizeBytes: Long,
    val receivedAtEpochMs: Long
)

@Singleton
class WearRunLogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private val logsDir = File(context.filesDir, "wear_run_logs").apply { mkdirs() }
    private val _logs = MutableStateFlow(loadAllSync())
    val logs: StateFlow<List<SyncedWearRunLog>> = _logs.asStateFlow()

    suspend fun saveLog(meta: WearRunLogMeta, content: String) {
        withContext(Dispatchers.IO) {
            synchronized(this@WearRunLogRepository) {
                logsDir.mkdirs()
                val logFile = File(logsDir, "${meta.sessionId}.log")
                val metaFile = File(logsDir, "${meta.sessionId}.meta.json")
                logFile.writeText(content)
                metaFile.writeText(json.encodeToString(meta))
                _logs.value = loadAllSync()
            }
        }
    }

    suspend fun readLogText(sessionId: String): String = withContext(Dispatchers.IO) {
        val logFile = File(logsDir, "$sessionId.log")
        if (logFile.exists()) logFile.readText() else "Log file not found."
    }

    suspend fun deleteLog(sessionId: String) {
        withContext(Dispatchers.IO) {
            synchronized(this@WearRunLogRepository) {
                File(logsDir, "$sessionId.log").delete()
                File(logsDir, "$sessionId.meta.json").delete()
                _logs.value = loadAllSync()
            }
        }
    }

    suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            synchronized(this@WearRunLogRepository) {
                logsDir.listFiles()?.forEach { it.delete() }
                _logs.value = emptyList()
            }
        }
    }

    private fun loadAllSync(): List<SyncedWearRunLog> {
        val files = logsDir.listFiles { _, name -> name.endsWith(".log") } ?: return emptyList()
        return files.mapNotNull { logFile ->
            val sessionId = logFile.name.removeSuffix(".log")
            val metaFile = File(logsDir, "$sessionId.meta.json")
            val meta = if (metaFile.exists()) {
                runCatching { json.decodeFromString<WearRunLogMeta>(metaFile.readText()) }.getOrNull()
            } else {
                null
            } ?: WearRunLogMeta(
                sessionId = sessionId,
                workoutName = "Watch Run Log",
                runMode = "UNKNOWN",
                startedAtEpochMs = logFile.lastModified(),
                endedAtEpochMs = logFile.lastModified(),
                durationSec = 0L,
                totalDistanceMeters = 0.0,
                rawFixesReceived = 0,
                acceptedFixes = 0,
                rejectedFixes = 0
            )
            SyncedWearRunLog(
                meta = meta,
                sizeBytes = logFile.length(),
                receivedAtEpochMs = logFile.lastModified()
            )
        }.sortedByDescending { it.meta.startedAtEpochMs }
    }
}

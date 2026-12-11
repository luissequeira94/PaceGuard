package dev.paceguard.app.wear.service

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.shared.model.WearRunLogMeta
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WearRunLogStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private val activeDir = File(context.filesDir, "active_run_logs").apply { mkdirs() }
    private val pendingDir = File(context.filesDir, "pending_run_logs").apply { mkdirs() }

    private val _pendingCount = MutableStateFlow(countPendingFiles())
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    fun createActiveLogFile(sessionId: String): File {
        activeDir.mkdirs()
        return File(activeDir, "$sessionId.log")
    }

    @Synchronized
    fun promoteActiveToPending(sessionId: String, activeFile: File, meta: WearRunLogMeta) {
        pendingDir.mkdirs()
        val targetLog = File(pendingDir, "$sessionId.log")
        val targetMeta = File(pendingDir, "$sessionId.meta.json")
        if (activeFile.exists()) {
            activeFile.copyTo(targetLog, overwrite = true)
            activeFile.delete()
        } else {
            targetLog.writeText("NO ACTIVE LOG CONTENT\n")
        }
        targetMeta.writeText(json.encodeToString(meta))
        refreshCount()
    }

    @Synchronized
    fun promoteOrphanedActiveLogs() {
        val orphans = activeDir.listFiles { _, name -> name.endsWith(".log") } ?: return
        for (file in orphans) {
            val sessionId = file.name.removeSuffix(".log")
            val modMs = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
            val fallbackMeta = WearRunLogMeta(
                sessionId = sessionId,
                workoutName = "Interrupted / Orphaned Run Log",
                runMode = "UNKNOWN",
                startedAtEpochMs = modMs,
                endedAtEpochMs = modMs,
                durationSec = 0L,
                totalDistanceMeters = 0.0,
                rawFixesReceived = 0,
                acceptedFixes = 0,
                rejectedFixes = 0,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
            )
            promoteActiveToPending(sessionId, file, fallbackMeta)
        }
    }

    @Synchronized
    fun listPending(): List<Pair<WearRunLogMeta, File>> {
        val logFiles = pendingDir.listFiles { _, name -> name.endsWith(".log") } ?: return emptyList()
        return logFiles.sortedBy { it.lastModified() }.mapNotNull { logFile ->
            val sessionId = logFile.name.removeSuffix(".log")
            val metaFile = File(pendingDir, "$sessionId.meta.json")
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
            meta to logFile
        }
    }

    @Synchronized
    fun deletePending(sessionId: String) {
        File(pendingDir, "$sessionId.log").delete()
        File(pendingDir, "$sessionId.meta.json").delete()
        refreshCount()
    }

    private fun countPendingFiles(): Int =
        pendingDir.listFiles { _, name -> name.endsWith(".log") }?.size ?: 0

    private fun refreshCount() {
        _pendingCount.value = countPendingFiles()
    }
}

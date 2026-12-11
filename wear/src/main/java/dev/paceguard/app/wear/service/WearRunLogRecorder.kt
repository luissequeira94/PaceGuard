package dev.paceguard.app.wear.service

import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WearRunLogRecorder {
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var writer: BufferedWriter? = null
    private var startMs: Long = 0L
    private var linesSinceFlush: Int = 0

    @Synchronized
    fun start(file: File, headerLines: List<String>) {
        closeQuietly()
        startMs = System.currentTimeMillis()
        linesSinceFlush = 0
        runCatching {
            file.parentFile?.mkdirs()
            val bw = BufferedWriter(FileWriter(file, false))
            writer = bw
            headerLines.forEach { line ->
                bw.write(line)
                bw.newLine()
            }
            bw.flush()
        }
    }

    @Synchronized
    fun log(tag: String, message: String) {
        val bw = writer ?: return
        val nowMs = System.currentTimeMillis()
        val elapsedSec = ((nowMs - startMs).coerceAtLeast(0L)) / 1000L
        val ts = synchronized(timeFmt) { timeFmt.format(Date(nowMs)) }
        runCatching {
            bw.write("[$ts +${elapsedSec}s] $tag $message")
            bw.newLine()
            linesSinceFlush++
            if (linesSinceFlush >= 10 || tag != "TICK") {
                bw.flush()
                linesSinceFlush = 0
            }
        }
    }

    @Synchronized
    fun finish(summaryLines: List<String>) {
        val bw = writer ?: return
        runCatching {
            bw.newLine()
            summaryLines.forEach { line ->
                bw.write(line)
                bw.newLine()
            }
            bw.flush()
        }
        closeQuietly()
    }

    private fun closeQuietly() {
        runCatching { writer?.close() }
        writer = null
    }
}

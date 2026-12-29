package com.junkfood.seal.util

import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object DownloadProgressTracker {

    data class DownloadStats(
        val percent: Float = 0f,
        val totalBytes: Long? = null,
        val downloadedBytes: Long? = null,
        val speedBytesPerSec: Long? = null,
        val etaSeconds: Long? = null,
    )

    private val lastProgressLineState = MutableStateFlow("")
    val lastProgressLine: StateFlow<String> = lastProgressLineState.asStateFlow()

    private val statsState = MutableStateFlow<DownloadStats?>(null)
    val stats: StateFlow<DownloadStats?> = statsState.asStateFlow()

    private val sizeRegex =
        Regex("""of\s+~?\s*([0-9]+(?:\.[0-9]+)?)\s*(B|KiB|MiB|GiB|TiB|KB|MB|GB|TB)""")
    private val speedRegex =
        Regex("""at\s+~?\s*([0-9]+(?:\.[0-9]+)?)\s*(B|KiB|MiB|GiB|TiB|KB|MB|GB|TB)/s""")
    private val etaRegex = Regex("""ETA\s+(\d+):(\d+)(?::(\d+))?""")
    private val percentRegex = Regex("""(\d+(?:\.\d+)?)%""")

    fun onProgressLine(line: String) {
        val cleaned = line.trim()
        if (cleaned.isEmpty()) return
        lastProgressLineState.value = cleaned
        parseLine(cleaned)?.let { statsState.value = it }
    }

    fun resetStats() {
        statsState.value = null
    }

    fun clearLastProgressLine() {
        lastProgressLineState.value = ""
        statsState.value = null
    }

    fun parseLine(line: String): DownloadStats? {
        if (!line.contains("[download]")) return null

        val percent = percentRegex.find(line)?.groupValues?.get(1)?.toFloatOrNull()
        val total = sizeRegex.find(line)?.let { m ->
            toBytes(m.groupValues[1].toDoubleOrNull() ?: return@let null, m.groupValues[2])
        }
        val speed = speedRegex.find(line)?.let { m ->
            toBytes(m.groupValues[1].toDoubleOrNull() ?: return@let null, m.groupValues[2])
        }
        val eta = etaRegex.find(line)?.let { m ->
            val a = m.groupValues[1].toLongOrNull() ?: 0L
            val b = m.groupValues[2].toLongOrNull() ?: 0L
            val c = m.groupValues[3].toLongOrNull()
            if (c != null) a * 3600 + b * 60 + c else a * 60 + b
        }

        val downloaded = if (percent != null && total != null) {
            ((total.toDouble() * percent) / 100.0).toLong()
        } else {
            null
        }

        if (percent == null && total == null && speed == null && eta == null) return null

        return DownloadStats(
            percent = (percent ?: 0f).coerceIn(0f, 100f),
            totalBytes = total,
            downloadedBytes = downloaded,
            speedBytesPerSec = speed,
            etaSeconds = eta,
        )
    }

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes < 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var i = 0
        while (value >= 1024.0 && i < units.lastIndex) {
            value /= 1024.0
            i++
        }
        return if (i == 0) {
            "${value.toLong()} ${units[i]}"
        } else {
            String.format(Locale.US, "%.2f %s", value, units[i])
        }
    }

    fun formatSpeed(bytesPerSec: Long?): String {
        if (bytesPerSec == null || bytesPerSec <= 0) return "—"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long?): String {
        if (seconds == null || seconds < 0) return "—"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    private fun toBytes(value: Double, unit: String): Long? {
        val multiplier = when (unit) {
            "B" -> 1.0
            "KiB", "KB" -> 1024.0
            "MiB", "MB" -> 1024.0 * 1024.0
            "GiB", "GB" -> 1024.0 * 1024.0 * 1024.0
            "TiB", "TB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
            else -> return null
        }
        return (value * multiplier).toLong()
    }

    fun sanitizeFileName(raw: String): String {
        return raw
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(180)
            .ifEmpty { "download" }
    }

    fun hasPartialDownload(directory: File): Boolean {
        if (!directory.exists() || !directory.isDirectory) return false
        return directory.listFiles { file ->
            file.isFile && file.name.endsWith(".part", ignoreCase = true)
        }?.isNotEmpty() == true
    }
}

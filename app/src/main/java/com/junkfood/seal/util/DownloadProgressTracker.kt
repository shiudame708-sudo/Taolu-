package com.junkfood.seal.util

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object DownloadProgressTracker {

    private val lastProgressLineState = MutableStateFlow("")
    val lastProgressLine: StateFlow<String> = lastProgressLineState.asStateFlow()

    fun onProgressLine(line: String) {
        val cleaned = line.trim()
        if (cleaned.isNotEmpty()) {
            lastProgressLineState.value = cleaned
        }
    }

    fun clearLastProgressLine() {
        lastProgressLineState.value = ""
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

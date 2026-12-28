/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal.download

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import androidx.core.content.ContextCompat
import com.junkfood.seal.util.DownloadProgressTracker
import com.junkfood.seal.util.NotificationUtil
import com.taolu.app.potoken.PoTokenProviderImpl
import com.taolu.app.util.StorageManager
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object SequentialDownloadEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val queue = ConcurrentLinkedQueue<JobItem>()
    private val running = AtomicBoolean(false)
    private var workerJob: Job? = null

    private val _activeJob = MutableStateFlow<JobItem?>(null)
    val activeJob: StateFlow<JobItem?> = _activeJob.asStateFlow()

    private val _pendingJobs = MutableStateFlow<List<JobItem>>(emptyList())
    val pendingJobs: StateFlow<List<JobItem>> = _pendingJobs.asStateFlow()

    enum class Mode {
        VIDEO,
        AUDIO_OPUS,
    }

    enum class Status {
        QUEUED,
        RUNNING,
        PAUSED,
        COMPLETED,
        FAILED,
        CANCELLED,
    }

    data class JobItem(
        val id: String,
        val url: String,
        val mode: Mode,
        val title: String = url,
        val outputDirPath: String,
        val status: Status = Status.QUEUED,
        val progress: Float = 0f,
        val error: String? = null,
    )

    fun enqueue(
        context: Context,
        url: String,
        mode: Mode,
        title: String = url,
        outputDir: File = defaultDir(context, mode),
        serviceClass: Class<*>? = null,
    ): JobItem {
        val appContext = context.applicationContext
        outputDir.mkdirs()

        val item = JobItem(
            id = "taolu_${System.nanoTime()}_${url.hashCode()}",
            url = url.trim(),
            mode = mode,
            title = title,
            outputDirPath = outputDir.absolutePath,
        )
        queue.add(item)
        syncQueue()

        serviceClass?.let {
            ContextCompat.startForegroundService(appContext, Intent(appContext, it))
        }
        startIfNeeded(appContext, serviceClass)
        return item
    }

    fun pauseActive(context: Context) {
        val current = _activeJob.value ?: return
        runCatching { YoutubeDL.getInstance().destroyProcessById(current.id) }
        _activeJob.value = current.copy(status = Status.PAUSED)
        NotificationUtil.updateProgress(
            context = context.applicationContext,
            notificationId = current.id.hashCode(),
            title = current.title,
            progress = (current.progress * 100).toInt().coerceIn(0, 100),
            indeterminate = true,
            paused = true,
        )
    }

    fun resumePartialFiles(
        context: Context,
        outputDir: File? = null,
        serviceClass: Class<*>? = null,
    ): Int {
        val dirs = outputDir?.let { listOf(it) } ?: listOf(
            StorageManager.getAudioDir(context),
            StorageManager.getVideoDir(context),
        )
        var added = 0
        for (dir in dirs) {
            val parts = dir.listFiles { f -> f.isFile && f.name.endsWith(".part", true) }
                ?.sortedBy { it.lastModified() }
                .orEmpty()
            for (part in parts) {
                val url = findSidecarUrl(part) ?: continue
                val exists = queue.any { it.url == url } || _activeJob.value?.url == url
                if (exists) continue
                val mode = if (part.name.contains(".opus", true)) Mode.AUDIO_OPUS else Mode.VIDEO
                queue.add(
                    JobItem(
                        id = "resume_${part.name.hashCode()}",
                        url = url,
                        mode = mode,
                        title = part.name.removeSuffix(".part"),
                        outputDirPath = dir.absolutePath,
                    ),
                )
                added++
            }
        }
        if (added > 0) {
            syncQueue()
            serviceClass?.let {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, it),
                )
            }
            startIfNeeded(context.applicationContext, serviceClass)
        }
        return added
    }

    fun cancelAll(context: Context, serviceClass: Class<*>? = null) {
        queue.clear()
        _activeJob.value?.let { current ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(current.id) }
            _activeJob.value = current.copy(status = Status.CANCELLED)
        }
        syncQueue()
        serviceClass?.let {
            context.applicationContext.stopService(Intent(context.applicationContext, it))
        }
    }

    private fun startIfNeeded(context: Context, serviceClass: Class<*>?) {
        if (!running.compareAndSet(false, true)) return
        workerJob = scope.launch {
            try {
                mutex.withLock {
                    while (true) {
                        val next = queue.poll() ?: break
                        syncQueue()
                        runItem(context, next)
                        delay(200L)
                    }
                }
            } finally {
                _activeJob.value = null
                running.set(false)
                syncQueue()
                serviceClass?.let {
                    context.stopService(Intent(context, it))
                }
            }
        }
    }

    private fun extractYouTubeVideoId(url: String): String? {
        val regex = Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})")
        return regex.find(url)?.groupValues?.get(1)
    }

    private suspend fun runItem(context: Context, item: JobItem) {
        val notifId = item.id.hashCode()
        val outDir = File(item.outputDirPath).apply { mkdirs() }
        val sidecar = File(outDir, ".taolu_${item.id.hashCode()}.url").apply { writeText(item.url) }

        val current = item.copy(status = Status.RUNNING, error = null)
        _activeJob.value = current

        NotificationUtil.updateProgress(
            context,
            notifId,
            item.title,
            0,
            indeterminate = true,
            paused = false,
        )

        val videoId = extractYouTubeVideoId(item.url)
        val poTokenResult = if (videoId != null) {
            runCatching { PoTokenProviderImpl.getWebClientPoToken(videoId, context) }.getOrNull()
        } else {
            null
        }

        val request = YoutubeDLRequest(item.url).apply {
            addOption("-P", outDir.absolutePath)
            addOption("-o", "%(title).180B [%(id)s].%(ext)s")
            addOption("--continue")
            addOption("--part")
            addOption("--no-mtime")
            addOption("--newline")
            addOption("--no-check-certificate")
            if (poTokenResult != null) {
                addOption(
                    "--extractor-args",
                    "youtube:player_client=web;po_token=web.gvs+${poTokenResult.streamingPot},web.player+${poTokenResult.playerPot};visitor_data=${poTokenResult.visitorData}",
                )
            }
            when (item.mode) {
                Mode.VIDEO -> {
                    addOption(
                        "-f",
                        "bestvideo[vcodec^=avc1][height<=1080]+bestaudio[acodec^=mp4a]/bestvideo[vcodec^=avc1]+bestaudio[acodec^=mp4a]/best[ext=mp4]/best"
                    )
                    addOption("--merge-output-format", "mp4")
                }

                Mode.AUDIO_OPUS -> {
                    addOption("-f", "bestaudio[acodec=opus]/bestaudio")
                    addOption("--remux-video", "opus")
                }
            }
        }

        // Snapshot de archivos antes de la descarga (para escanear solo los nuevos)
        val filesBefore = outDir.listFiles { f ->
            f.isFile && !f.name.startsWith(".taolu_") && !f.name.endsWith(".part")
        }?.map { it.absolutePath }?.toSet() ?: emptySet()

        try {
            val res = YoutubeDL.getInstance().execute(request, item.id) { progress, _, line ->
                val pct = progress.coerceIn(0f, 100f)
                _activeJob.value =
                    _activeJob.value?.takeIf { it.id == item.id }?.copy(progress = pct / 100f)
                NotificationUtil.updateProgress(
                    context,
                    notifId,
                    item.title,
                    pct.toInt(),
                    pct <= 0f,
                    paused = false,
                )
                if (!line.isNullOrBlank()) DownloadProgressTracker.onProgressLine(line)
            }
            if (res.exitCode == 0) {
                if (sidecar.exists()) sidecar.delete()
                scanNewFiles(context, outDir, filesBefore)
                NotificationUtil.notifyCompletedSilently(context, notifId, item.title)
                _activeJob.value = current.copy(status = Status.COMPLETED, progress = 1f)
            } else {
                val msg = res.out ?: "Exit code ${res.exitCode}"
                NotificationUtil.notifyFailedSilently(context, notifId, item.title, msg)
                _activeJob.value = current.copy(status = Status.FAILED, error = msg)
            }
        } catch (t: Throwable) {
            if (_activeJob.value?.status == Status.PAUSED) {
                queue.add(current.copy(status = Status.QUEUED))
                syncQueue()
            } else {
                val msg = t.message ?: t::class.java.simpleName
                NotificationUtil.notifyFailedSilently(context, notifId, item.title, msg)
                _activeJob.value = current.copy(status = Status.FAILED, error = msg)
            }
        }
    }

    /**
     * Escanea solo los archivos nuevos que aparecieron en [dir] después de la descarga.
     * Evita reescanear toda la carpeta (que con 900+ archivos es lento).
     */
    private fun scanNewFiles(context: Context, dir: File, before: Set<String>) {
        val files = dir.listFiles { f ->
            f.isFile && !f.name.startsWith(".taolu_") && !f.name.endsWith(".part")
        }?.map { it.absolutePath }?.filter { it !in before } ?: return
        if (files.isNotEmpty()) {
            MediaScannerConnection.scanFile(context, files.toTypedArray(), null, null)
        }
    }

    private fun findSidecarUrl(part: File): String? {
        val dir = part.parentFile ?: return null
        return dir.listFiles { f ->
            f.isFile && f.name.startsWith(".taolu_") && f.name.endsWith(".url")
        }
            ?.minByOrNull { kotlin.math.abs(it.lastModified() - part.lastModified()) }
            ?.readText()
            ?.trim()
            ?.takeIf { it.startsWith("http") }
    }

    private fun syncQueue() {
        _pendingJobs.value = queue.toList()
    }

    private fun defaultDir(context: Context, mode: Mode): File {
        return if (mode == Mode.AUDIO_OPUS) {
            StorageManager.getAudioDir(context).apply { mkdirs() }
        } else {
            StorageManager.getVideoDir(context).apply { mkdirs() }
        }
    }
}

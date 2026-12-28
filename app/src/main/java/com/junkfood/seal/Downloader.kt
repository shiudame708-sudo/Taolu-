package com.junkfood.seal

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.DownloadProgressTracker
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PreferenceUtil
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

object Downloader {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val pendingQueue = ConcurrentLinkedQueue<DownloadTask>()
    private val activeTaskState = MutableStateFlow<DownloadTask?>(null)
    private val queueState = MutableStateFlow<List<DownloadTask>>(emptyList())
    private val isRunnerActive = AtomicBoolean(false)
    private var runnerJob: Job? = null

    val activeTask: StateFlow<DownloadTask?> = activeTaskState.asStateFlow()
    val queue: StateFlow<List<DownloadTask>> = queueState.asStateFlow()

    enum class MediaMode {
        VIDEO,
        AUDIO_OPUS,
    }

    enum class TaskStatus {
        QUEUED,
        RUNNING,
        PAUSED,
        COMPLETED,
        FAILED,
        CANCELLED,
    }

    data class DownloadTask(
        val id: String,
        val url: String,
        val mode: MediaMode,
        val title: String = url,
        val outputDirPath: String,
        val status: TaskStatus = TaskStatus.QUEUED,
        val progress: Float = 0f,
        val etaSeconds: Long = -1L,
        val errorMessage: String? = null,
    )

    fun enqueue(
        context: Context,
        url: String,
        mode: MediaMode,
        title: String = url,
        outputDir: File = defaultOutputDir(context),
    ): DownloadTask {
        val appContext = context.applicationContext
        outputDir.mkdirs()

        val task = DownloadTask(
            id = "${System.nanoTime()}_${url.hashCode()}",
            url = url.trim(),
            mode = mode,
            title = title,
            outputDirPath = outputDir.absolutePath,
            status = TaskStatus.QUEUED,
        )

        pendingQueue.add(task)
        publishQueueSnapshot()
        ensureForegroundServiceStarted(appContext)
        startSequentialRunnerIfNeeded(appContext)
        return task
    }

    fun resumeInterruptedDownloads(
        context: Context,
        outputDir: File = defaultOutputDir(context),
    ): Int {
        val appContext = context.applicationContext
        val partFiles = findPartialFiles(outputDir)
        if (partFiles.isEmpty()) return 0

        var restored = 0
        partFiles.forEach { partFile ->
            val inferredUrl = readSidecarUrl(partFile) ?: return@forEach
            val mode = if (partFile.name.contains(".opus", ignoreCase = true) ||
                partFile.name.contains(".m4a", ignoreCase = true) ||
                partFile.name.contains(".webm", ignoreCase = true) &&
                !partFile.name.contains(".f", ignoreCase = true)
            ) {
                MediaMode.AUDIO_OPUS
            } else {
                MediaMode.VIDEO
            }

            val task = DownloadTask(
                id = "resume_${partFile.name.hashCode()}",
                url = inferredUrl,
                mode = mode,
                title = partFile.name.removeSuffix(".part"),
                outputDirPath = outputDir.absolutePath,
                status = TaskStatus.QUEUED,
                errorMessage = null,
            )

            val alreadyInQueue = pendingQueue.any { it.url == task.url } ||
                activeTaskState.value?.url == task.url

            if (!alreadyInQueue) {
                pendingQueue.add(task)
                restored++
            }
        }

        if (restored > 0) {
            publishQueueSnapshot()
            ensureForegroundServiceStarted(appContext)
            startSequentialRunnerIfNeeded(appContext)
        }
        return restored
    }

    fun pauseActiveTask(context: Context) {
        val current = activeTaskState.value ?: return
        val processId = current.id
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (_: Throwable) {
            // Ignorar si el proceso ya terminó o no está registrado
        }
        activeTaskState.value = current.copy(status = TaskStatus.PAUSED)
        NotificationUtil.updateProgress(
            context = context.applicationContext,
            notificationId = current.id.hashCode(),
            title = current.title,
            progress = (current.progress * 100).toInt().coerceIn(0, 100),
            indeterminate = true,
            paused = true,
        )
    }

    fun cancelAll(context: Context) {
        pendingQueue.clear()
        val current = activeTaskState.value
        if (current != null) {
            try {
                YoutubeDL.getInstance().destroyProcessById(current.id)
            } catch (_: Throwable) {
            }
            activeTaskState.value = current.copy(status = TaskStatus.CANCELLED)
        }
        publishQueueSnapshot()
        stopForegroundService(context.applicationContext)
    }

    private fun startSequentialRunnerIfNeeded(context: Context) {
        if (!isRunnerActive.compareAndSet(false, true)) return

        runnerJob = scope.launch {
            try {
                queueMutex.withLock {
                    while (true) {
                        val nextTask = pendingQueue.poll() ?: break
                        publishQueueSnapshot()
                        executeSingleTask(context, nextTask)
                        delay(250L)
                    }
                }
            } finally {
                activeTaskState.value = null
                isRunnerActive.set(false)
                publishQueueSnapshot()
                stopForegroundService(context)
            }
        }
    }

    private suspend fun executeSingleTask(context: Context, task: DownloadTask) {
        val notificationId = task.id.hashCode()
        val outputDir = File(task.outputDirPath).apply { mkdirs() }
        val sidecarFile = File(outputDir, ".taolu_${task.id.hashCode()}.url")
        sidecarFile.writeText(task.url)

        val runningTask = task.copy(status = TaskStatus.RUNNING, errorMessage = null)
        activeTaskState.value = runningTask

        NotificationUtil.updateProgress(
            context = context,
            notificationId = notificationId,
            title = task.title,
            progress = 0,
            indeterminate = true,
            paused = false,
        )

        val request = buildYtDlpRequest(task, outputDir)

        try {
            val response = YoutubeDL.getInstance().execute(
                request,
                task.id,
            ) { progress, etaInSeconds, line ->
                val clamped = progress.coerceIn(0f, 100f)
                val updated = activeTaskState.value?.let { current ->
                    if (current.id == task.id) {
                        current.copy(
                            progress = clamped / 100f,
                            etaSeconds = etaInSeconds,
                        )
                    } else {
                        current
                    }
                }
                if (updated != null) {
                    activeTaskState.value = updated
                }
                NotificationUtil.updateProgress(
                    context = context,
                    notificationId = notificationId,
                    title = updated?.title ?: task.title,
                    progress = clamped.toInt(),
                    indeterminate = clamped <= 0f,
                    paused = false,
                )
                if (!line.isNullOrBlank()) {
                    DownloadProgressTracker.onProgressLine(line)
                }
            }

            val finalTask = if (response.exitCode == 0) {
                cleanupSidecarAndParts(outputDir, sidecarFile, task.url)
                NotificationUtil.notifyCompletedSilently(
                    context = context,
                    notificationId = notificationId,
                    title = task.title,
                )
                runningTask.copy(status = TaskStatus.COMPLETED, progress = 1f)
            } else {
                val err = response.out ?: "Exit code ${response.exitCode}"
                NotificationUtil.notifyFailedSilently(
                    context = context,
                    notificationId = notificationId,
                    title = task.title,
                    reason = err,
                )
                runningTask.copy(status = TaskStatus.FAILED, errorMessage = err)
            }
            activeTaskState.value = finalTask
        } catch (t: Throwable) {
            val wasPaused = activeTaskState.value?.status == TaskStatus.PAUSED
            if (wasPaused) {
                pendingQueue.add(
                    runningTask.copy(status = TaskStatus.QUEUED)
                )
                publishQueueSnapshot()
            } else {
                val msg = t.message ?: t::class.java.simpleName
                NotificationUtil.notifyFailedSilently(
                    context = context,
                    notificationId = notificationId,
                    title = task.title,
                    reason = msg,
                )
                activeTaskState.value = runningTask.copy(
                    status = TaskStatus.FAILED,
                    errorMessage = msg,
                )
            }
        }
    }

    private fun buildYtDlpRequest(task: DownloadTask, outputDir: File): YoutubeDLRequest {
        return YoutubeDLRequest(task.url).apply {
            addOption("-P", outputDir.absolutePath)
            addOption("-o", "%(title).180B [%(id)s].%(ext)s")
            addOption("--continue")
            addOption("--part")
            addOption("--no-mtime")
            addOption("--newline")

            when (task.mode) {
                MediaMode.VIDEO -> {
                    addOption("-f", "bestvideo+bestaudio/best")
                    addOption("--merge-output-format", "mp4")
                }
                MediaMode.AUDIO_OPUS -> {
                    addOption("-f", "bestaudio[acodec=opus]/bestaudio")
                    addOption("--remux-video", "opus")
                }
            }

            if (PreferenceUtil.getBoolean("cookies", false)) {
                val cookiesFile = File(outputDir.parentFile ?: outputDir, "cookies.txt")
                if (cookiesFile.exists()) {
                    addOption("--cookies", cookiesFile.absolutePath)
                }
            }
        }
    }

    private fun findPartialFiles(outputDir: File): List<File> {
        if (!outputDir.exists() || !outputDir.isDirectory) return emptyList()
        return outputDir.listFiles { file ->
            file.isFile && file.name.endsWith(".part", ignoreCase = true)
        }?.sortedBy { it.lastModified() } ?: emptyList()
    }

    private fun readSidecarUrl(partFile: File): String? {
        val dir = partFile.parentFile ?: return null
        val sidecars = dir.listFiles { file ->
            file.isFile && file.name.startsWith(".taolu_") && file.name.endsWith(".url")
        } ?: return null
        return sidecars
            .minByOrNull { kotlin.math.abs(it.lastModified() - partFile.lastModified()) }
            ?.readText()
            ?.trim()
            ?.takeIf { it.startsWith("http") }
    }

    private fun cleanupSidecarAndParts(outputDir: File, sidecarFile: File, url: String) {
        if (sidecarFile.exists()) sidecarFile.delete()
        outputDir.listFiles { file ->
            file.isFile && file.name.startsWith(".taolu_") && file.name.endsWith(".url") &&
                runCatching { file.readText().trim() == url }.getOrDefault(false)
        }?.forEach { it.delete() }
    }

    private fun publishQueueSnapshot() {
        queueState.value = pendingQueue.toList()
    }

    private fun defaultOutputDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "TaoluDownloads").apply { mkdirs() }
    }

    private fun ensureForegroundServiceStarted(context: Context) {
        val intent = Intent(context, DownloadService::class.java)
        ContextCompat.startForegroundService(context, intent)
    }

    private fun stopForegroundService(context: Context) {
        val intent = Intent(context, DownloadService::class.java)
        context.stopService(intent)
    }

    fun isProcessAlive(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
        val myPid = Process.myPid()
        return am.runningAppProcesses?.any { it.pid == myPid } ?: true
    }

    fun sdkAtLeast(version: Int): Boolean = Build.VERSION.SDK_INT >= version
}

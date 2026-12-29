/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal.download

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import com.junkfood.seal.util.DownloadProgressTracker
import com.junkfood.seal.util.NotificationUtil
import com.taolu.app.cookies.CookieManager
import com.taolu.app.potoken.PoTokenProviderImpl
import com.taolu.app.util.StorageManager
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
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

    @Volatile private var pauseRequested = false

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
        val totalBytes: Long? = null,
        val downloadedBytes: Long? = null,
        val speedBytesPerSec: Long? = null,
        val etaSeconds: Long? = null,
    )

    private val RATE_LIMIT_RETRY_DELAYS_MS = longArrayOf(60_000L, 180_000L, 600_000L)
    private val BOT_CHECK_RETRY_DELAYS_MS = longArrayOf(180_000L, 600_000L, 1_800_000L)
    private val NETWORK_RETRY_DELAYS_MS = longArrayOf(5_000L, 15_000L, 30_000L)

    private val downloadsSinceBotCheck = AtomicInteger(0)
    @Volatile private var lastBotCheckAtMs: Long = 0L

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

        pauseRequested = false
        serviceClass?.let {
            ContextCompat.startForegroundService(appContext, Intent(appContext, it))
        }
        startIfNeeded(appContext, serviceClass)
        return item
    }

    fun pauseActive(context: Context) {
        val current = _activeJob.value ?: return
        pauseRequested = true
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

    fun resumeQueue(context: Context, serviceClass: Class<*>? = null) {
        pauseRequested = false
        serviceClass?.let {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, it),
            )
        }
        startIfNeeded(context.applicationContext, serviceClass)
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
        pauseRequested = false
        queue.clear()
        _activeJob.value?.let { current ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(current.id) }
            _activeJob.value = current.copy(status = Status.CANCELLED)
        }
        workerJob?.cancel()
        workerJob = null
        running.set(false)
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
                        if (pauseRequested) break
                        val next = queue.poll() ?: break
                        syncQueue()
                        val stopQueue = runItem(context, next)
                        if (stopQueue) break
                        if (pauseRequested) break
                        if (queue.isNotEmpty()) {
                            val sleepMs = computeDelayBetweenDownloadsMs()
                            delay(sleepMs)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                // cancelAll() solicitó cortar el worker y las esperas
            } finally {
                _activeJob.value = null
                running.set(false)
                syncQueue()
                if (!pauseRequested) {
                    serviceClass?.let {
                        context.stopService(Intent(context, it))
                    }
                }
            }
        }
    }

    private fun computeDelayBetweenDownloadsMs(): Long {
        val now = System.currentTimeMillis()
        val withinBotCheckCooldown = (now - lastBotCheckAtMs) < 30 * 60 * 1000L
        if (withinBotCheckCooldown) {
            return Random.nextLong(60_000L, 90_000L)
        }
        val count = downloadsSinceBotCheck.get()
        return if (count < 2) {
            Random.nextLong(5_000L, 10_000L)
        } else {
            Random.nextLong(20_000L, 40_000L)
        }
    }

    private fun extractYouTubeVideoId(url: String): String? {
        val regex = Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})")
        return regex.find(url)?.groupValues?.get(1)
    }

    private suspend fun runItem(context: Context, item: JobItem): Boolean {
        var attempt = 0
        var botCheckAttempt = 0
        var networkAttempt = 0
        DownloadProgressTracker.resetStats()
        while (true) {
            if (pauseRequested) {
                queue.add(item.copy(status = Status.QUEUED))
                syncQueue()
                return false
            }
            val notifId = item.id.hashCode()
            val outDir = File(item.outputDirPath).apply { mkdirs() }
            val sidecar = File(outDir, ".taolu_${item.id.hashCode()}.url").apply { writeText(item.url) }

            val current = item.copy(
                status = Status.RUNNING,
                error = null,
                totalBytes = null,
                downloadedBytes = null,
                speedBytesPerSec = null,
                etaSeconds = null,
            )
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
                addOption("--sleep-requests", "1")
                addOption("--retry-sleep", "5")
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
                if (CookieManager.hasCookies(context)) {
                    addOption("--cookies", CookieManager.getCookiesFile(context).absolutePath)
                }
            }

            val filesBefore = outDir.listFiles { f ->
                f.isFile && !f.name.startsWith(".taolu_") && !f.name.endsWith(".part")
            }?.map { it.absolutePath }?.toSet() ?: emptySet()

            try {
                val res = YoutubeDL.getInstance().execute(request, item.id) { progress, _, line ->
                    val pct = progress.coerceIn(0f, 100f)
                    val stats = if (!line.isNullOrBlank()) {
                        DownloadProgressTracker.onProgressLine(line)
                        DownloadProgressTracker.parseLine(line)
                    } else {
                        null
                    }
                    _activeJob.value =
                        _activeJob.value?.takeIf { it.id == item.id }?.copy(
                            progress = pct / 100f,
                            totalBytes = stats?.totalBytes ?: _activeJob.value?.totalBytes,
                            downloadedBytes = stats?.downloadedBytes ?: _activeJob.value?.downloadedBytes,
                            speedBytesPerSec = stats?.speedBytesPerSec ?: _activeJob.value?.speedBytesPerSec,
                            etaSeconds = stats?.etaSeconds ?: _activeJob.value?.etaSeconds,
                        )
                    NotificationUtil.updateProgress(
                        context,
                        notifId,
                        item.title,
                        pct.toInt(),
                        pct <= 0f,
                        paused = false,
                    )
                }
                if (res.exitCode == 0) {
                    if (sidecar.exists()) sidecar.delete()
                    scanNewFiles(context, outDir, filesBefore)
                    NotificationUtil.notifyCompletedSilently(context, notifId, item.title)
                    _activeJob.value = current.copy(status = Status.COMPLETED, progress = 1f)
                    downloadsSinceBotCheck.incrementAndGet()
                    DownloadProgressTracker.clearLastProgressLine()
                    return false
                } else {
                    val msg = res.out ?: "Exit code ${res.exitCode}"
                    if (pauseRequested) {
                        queue.add(item.copy(status = Status.QUEUED))
                        syncQueue()
                        return false
                    }
                    if (isBotCheck(msg)) {
                        val action = handleBotCheck(context, item, notifId, botCheckAttempt)
                        if (action == RateLimitAction.RETRY) {
                            botCheckAttempt++
                            continue
                        }
                        _activeJob.value = current.copy(status = Status.FAILED, error = botCheckErrorMessage(botCheckAttempt))
                        NotificationUtil.notifyFailedSilently(context, notifId, item.title, _activeJob.value!!.error!!)
                        return true
                    }
                    if (isRateLimited(msg)) {
                        val handled = handleRateLimit(context, item, notifId, attempt)
                        if (handled == RateLimitAction.RETRY) {
                            attempt++
                            continue
                        }
                        _activeJob.value = current.copy(status = Status.FAILED, error = rateLimitErrorMessage(attempt))
                        NotificationUtil.notifyFailedSilently(context, notifId, item.title, _activeJob.value!!.error!!)
                        return true
                    }
                    if (isNetworkError(msg)) {
                        val handled = handleNetworkError(context, item, notifId, networkAttempt)
                        if (handled == RateLimitAction.RETRY) {
                            networkAttempt++
                            continue
                        }
                        _activeJob.value = current.copy(status = Status.FAILED, error = networkErrorMessage(networkAttempt))
                        NotificationUtil.notifyFailedSilently(context, notifId, item.title, _activeJob.value!!.error!!)
                        return false
                    }
                    NotificationUtil.notifyFailedSilently(context, notifId, item.title, msg)
                    _activeJob.value = current.copy(status = Status.FAILED, error = msg)
                    return false
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: t::class.java.simpleName
                if (pauseRequested) {
                    queue.add(item.copy(status = Status.QUEUED))
                    syncQueue()
                    return false
                }
                if (isBotCheck(msg)) {
                    val action = handleBotCheck(context, item, notifId, botCheckAttempt)
                    if (action == RateLimitAction.RETRY) {
                        botCheckAttempt++
                        continue
                    }
                    _activeJob.value = current.copy(status = Status.FAILED, error = botCheckErrorMessage(botCheckAttempt))
                    NotificationUtil.notifyFailedSilently(context, notifId, item.title, _activeJob.value!!.error!!)
                    return true
                }
                if (isRateLimited(msg)) {
                    val handled = handleRateLimit(context, item, notifId, attempt)
                    if (handled == RateLimitAction.RETRY) {
                        attempt++
                        continue
                    }
                    _activeJob.value = current.copy(status = Status.FAILED, error = rateLimitErrorMessage(attempt))
                    NotificationUtil.notifyFailedSilently(context, notifId, item.title, _activeJob.value!!.error!!)
                    return true
                }
                if (isNetworkError(msg)) {
                    val handled = handleNetworkError(context, item, notifId, networkAttempt)
                    if (handled == RateLimitAction.RETRY) {
                        networkAttempt++
                        continue
                    }
                    _activeJob.value = current.copy(status = Status.FAILED, error = networkErrorMessage(networkAttempt))
                    NotificationUtil.notifyFailedSilently(context, notifId, item.title, _activeJob.value!!.error!!)
                    return false
                }
                NotificationUtil.notifyFailedSilently(context, notifId, item.title, msg)
                _activeJob.value = current.copy(status = Status.FAILED, error = msg)
                return false
            }
        }
    }

    private enum class RateLimitAction { RETRY, FAIL }

    private fun isRateLimited(message: String): Boolean {
        val lower = message.lowercase()
        return lower.contains("http error 429") ||
            lower.contains("429: too many requests") ||
            lower.contains("rate-limited") ||
            lower.contains("rate limited")
    }

    private fun isBotCheck(message: String): Boolean {
        val lower = message.lowercase()
        return lower.contains("not a bot") ||
            lower.contains("sign in to confirm")
    }

    private fun isNetworkError(message: String): Boolean {
        val lower = message.lowercase()
        return lower.contains("errno 7") ||
            lower.contains("failed to resolve") ||
            lower.contains("name or service not known") ||
            lower.contains("temporary failure in name resolution") ||
            lower.contains("no address associated with hostname") ||
            lower.contains("network is unreachable")
    }

    private suspend fun handleNetworkError(
        context: Context,
        item: JobItem,
        notifId: Int,
        attempt: Int,
    ): RateLimitAction {
        if (attempt >= NETWORK_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        val message = "Sin conexión o DNS falló. Esperando red..."
        _activeJob.value = _activeJob.value?.copy(
            status = Status.PAUSED,
            error = message,
        )
        NotificationUtil.notifyFailedSilently(context, notifId, item.title, message)

        waitForValidatedNetwork(context, maxWaitMs = 60_000L)

        delay(NETWORK_RETRY_DELAYS_MS[attempt])
        return RateLimitAction.RETRY
    }

    private suspend fun waitForValidatedNetwork(context: Context, maxWaitMs: Long) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < maxWaitMs) {
            val network = cm.activeNetwork ?: run {
                delay(2_000L)
                return@run null
            }
            val caps = cm.getNetworkCapabilities(network)
            val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            if (validated) return
            delay(2_000L)
        }
    }

    private fun networkErrorMessage(attempt: Int): String =
        "Sin conexión o fallo de DNS (Errno 7). Reintentos agotados ($attempt). Revisa tu red y reintenta."

    private suspend fun handleRateLimit(
        context: Context,
        item: JobItem,
        notifId: Int,
        attempt: Int,
    ): RateLimitAction {
        if (attempt >= RATE_LIMIT_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        val base = RATE_LIMIT_RETRY_DELAYS_MS[attempt]
        val jitter = (base * 0.2).toLong()
        val waitMs = base + Random.nextLong(-jitter, jitter + 1)
        val waitMinutes = waitMs / 60_000L
        val message = "YouTube bloqueó temporalmente (429). Reintentando en $waitMinutes min."
        _activeJob.value = _activeJob.value?.copy(
            status = Status.PAUSED,
            error = message,
        )
        NotificationUtil.notifyFailedSilently(context, notifId, item.title, message)
        delay(waitMs)
        return RateLimitAction.RETRY
    }

    private suspend fun handleBotCheck(
        context: Context,
        item: JobItem,
        notifId: Int,
        attempt: Int,
    ): RateLimitAction {
        if (attempt >= BOT_CHECK_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        val base = BOT_CHECK_RETRY_DELAYS_MS[attempt]
        val jitter = (base * 0.2).toLong()
        val waitMs = base + Random.nextLong(-jitter, jitter + 1)
        val waitMinutes = waitMs / 60_000L
        val message = "YouTube pidió verificación (bot check). Reintentando en $waitMinutes min."
        _activeJob.value = _activeJob.value?.copy(
            status = Status.PAUSED,
            error = message,
        )
        NotificationUtil.notifyFailedSilently(context, notifId, item.title, message)
        lastBotCheckAtMs = System.currentTimeMillis()
        downloadsSinceBotCheck.set(0)
        delay(waitMs)
        return RateLimitAction.RETRY
    }

    private fun rateLimitErrorMessage(attempt: Int): String =
        "YouTube bloqueó temporalmente (429). Reintentos agotados ($attempt). Espera unos minutos y reintenta."

    private fun botCheckErrorMessage(attempt: Int): String =
        "YouTube pidió verificación (bot check). Reintentos agotados ($attempt). Espera unos minutos y reintenta."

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

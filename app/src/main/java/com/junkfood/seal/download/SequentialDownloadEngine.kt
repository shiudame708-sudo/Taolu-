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
import com.junkfood.seal.R
import com.junkfood.seal.util.DownloadProgressTracker
import com.junkfood.seal.util.NotificationUtil
import com.taolu.app.cookies.CookieManager
import com.taolu.app.potoken.PoTokenProviderImpl
import com.taolu.app.util.StorageManager
import com.taolu.app.util.text
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Una calidad que YouTube ofrece para un video, ya consultada por [VideoQualityFetcher]. */
data class VideoQuality(
    val label: String,
    val fps: Int?,
    val maxHeight: Int,
    val sizeBytes: Long?,
    val formatSelector: String,
    // false: este celular no tiene cómo reproducirla
    val playable: Boolean,
    val videoTitle: String?,
    // Respuesta de YouTube guardada: evita preguntarle otra vez al descargar
    val infoJsonPath: String,
)

object SequentialDownloadEngine {

    // El PO Token aún no funciona y puede retrasar cada descarga hasta 30 s o más.
    // Volver a true solo cuando PoTokenWebView lea bien las respuestas de YouTube.
    private const val PO_TOKEN_ENABLED = false

    // Cliente de YouTube que no exige resolver un reto de JavaScript. Ese reto tarda más
    // de 10 s en cada video. Si no trae la calidad pedida, se repite con los normales.
    internal const val FAST_CLIENT = "youtube:player_client=visionos"
    // Si YouTube rechaza el modo rápido, no se vuelve a intentar durante este tiempo
    private const val FAST_MODE_COOLDOWN_MS = 30 * 60 * 1000L
    @Volatile private var fastModeRejectedAtMs = 0L

    // Los enlaces de YouTube vencen a las pocas horas
    private const val SAVED_INFO_MAX_AGE_MS = 4 * 60 * 60 * 1000L

    // Una sola notificación: el progreso ocupa la del servicio en primer plano
    private const val PROGRESS_NOTIFICATION_ID = NotificationUtil.SERVICE_NOTIFICATION_ID
    private const val NOTIFICATION_INTERVAL_MS = 500L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val queue = ConcurrentLinkedDeque<JobItem>()
    private val running = AtomicBoolean(false)
    private var workerJob: Job? = null

    @Volatile private var pauseRequested = false

    // Protege los tres campos siguientes junto con pauseRequested y running
    private val stateLock = Any()
    // Descarga pausada: se conserva fuera de la cola y vuelve al frente al reanudar
    private var pausedItem: JobItem? = null
    // Id de la descarga cuyo proceso mató pauseActive()
    @Volatile private var interruptedId: String? = null
    // Sube en cada cancelAll(): un worker viejo no puede tocar el estado del nuevo
    private var generation = 0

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
        // Paso actual de la preparación y desde cuándo
        val step: String? = null,
        val stepSinceMs: Long = 0L,
        // Calidad elegida; sin elegir usa la mejor hasta 1080p, o con maxQuality la
        // más alta que este celular reproduzca
        val quality: VideoQuality? = null,
        val maxQuality: Boolean = false,
        // Aviso de que la descarga se cortó y siguió sola
        val notice: String? = null,
    )

    private val RATE_LIMIT_RETRY_DELAYS_MS = longArrayOf(60_000L, 180_000L, 600_000L)
    private val BOT_CHECK_RETRY_DELAYS_MS = longArrayOf(180_000L, 600_000L, 1_800_000L)
    private val FORBIDDEN_RETRY_DELAYS_MS = longArrayOf(30_000L, 120_000L, 300_000L)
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
        quality: VideoQuality? = null,
        maxQuality: Boolean = false,
    ): JobItem {
        val appContext = context.applicationContext
        outputDir.mkdirs()

        val item = JobItem(
            id = "taolu_${System.nanoTime()}_${url.hashCode()}",
            url = url.trim(),
            mode = mode,
            title = title,
            outputDirPath = outputDir.absolutePath,
            quality = quality,
            maxQuality = maxQuality,
        )
        queue.add(item)
        syncQueue()

        releasePaused()
        serviceClass?.let {
            ContextCompat.startForegroundService(appContext, Intent(appContext, it))
        }
        startIfNeeded(appContext, serviceClass)
        return item
    }

    fun pauseActive(context: Context) {
        val current = _activeJob.value ?: return
        if (current.status != Status.RUNNING) return
        interruptedId = current.id
        pauseRequested = true
        _activeJob.value = current.copy(
            status = Status.PAUSED,
            error = null,
            speedBytesPerSec = null,
            etaSeconds = null,
        )
        runCatching { YoutubeDL.getInstance().destroyProcessById(current.id) }
        NotificationUtil.updateProgress(
            context = context.applicationContext,
            notificationId = PROGRESS_NOTIFICATION_ID,
            title = current.title,
            progress = (current.progress * 100).toInt().coerceIn(0, 100),
            indeterminate = true,
            paused = true,
        )
    }

    /** Deja la cola en pausa haya o no una descarga en marcha, sin perder nada. */
    fun pauseQueue(context: Context) {
        if (_activeJob.value?.status == Status.RUNNING) {
            pauseActive(context)
        } else if (running.get()) {
            // Entre una descarga y otra: el worker lo ve al terminar la espera
            pauseRequested = true
        }
    }

    fun resumeQueue(context: Context, serviceClass: Class<*>? = null) {
        releasePaused()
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
        val current = _activeJob.value
        val paused: JobItem?
        synchronized(stateLock) {
            generation++
            pauseRequested = false
            paused = pausedItem
            pausedItem = null
            interruptedId = null
            queue.clear()
            // Primero la corrutina y luego el proceso: así runItem() sabe que fue una cancelación
            workerJob?.cancel()
            workerJob = null
            _activeJob.value = null
            running.set(false)
        }
        syncQueue()
        current?.let {
            runCatching { YoutubeDL.getInstance().destroyProcessById(it.id) }
            deletePartialFiles(it)
        }
        paused?.let { deletePartialFiles(it) }
        serviceClass?.let {
            context.applicationContext.stopService(Intent(context.applicationContext, it))
        }
        NotificationUtil.cancelNotification(PROGRESS_NOTIFICATION_ID)
    }

    /** Quita la pausa y devuelve al frente de la cola la descarga pausada, si la hay. */
    private fun releasePaused() {
        synchronized(stateLock) {
            pauseRequested = false
            pausedItem?.let { queue.addFirst(it) }
            pausedItem = null
        }
        syncQueue()
    }

    /** Guarda [item] como pausado, o lo devuelve al frente si ya se pidió reanudar. */
    private fun holdPaused(item: JobItem) {
        synchronized(stateLock) {
            interruptedId = null
            val queued = latest(item).copy(status = Status.QUEUED)
            if (pauseRequested) pausedItem = queued else queue.addFirst(queued)
        }
        syncQueue()
    }

    /** El estado más reciente de [item], para no perder el progreso al pausar o reintentar. */
    private fun latest(item: JobItem): JobItem =
        _activeJob.value?.takeIf { it.id == item.id } ?: item

    /**
     * Borra lo que quedó a medias de [item]. Los archivos ya terminados no se tocan:
     * solo .part, .ytdl, temporales y pistas sueltas sin unir (por ejemplo ".f137.mp4").
     */
    private fun deletePartialFiles(item: JobItem) {
        val dir = File(item.outputDirPath)
        File(dir, sidecarName(item)).delete()
        val marker = "[${extractYouTubeVideoId(item.url) ?: return}]"
        val looseTrack = Regex("""\.f[\w-]+\.\w+""")
        dir.listFiles { f -> f.isFile && f.name.contains(marker) }?.forEach { file ->
            val suffix = file.name.substringAfterLast(marker)
            val isPartial = suffix.contains(".part") ||
                suffix.endsWith(".ytdl") ||
                suffix.startsWith(".temp.") ||
                looseTrack.matches(suffix)
            if (isPartial) file.delete()
        }
    }

    private fun sidecarName(item: JobItem): String = ".taolu_${item.id.hashCode()}.url"

    /** Solo hay una descarga a la vez: cualquier .url anterior quedó suelto. */
    private fun deleteOldSidecars(dir: File) {
        dir.listFiles { f ->
            f.isFile && f.name.startsWith(".taolu_") && f.name.endsWith(".url")
        }?.forEach { it.delete() }
    }

    private fun showWaiting(context: Context, title: String, message: String) {
        NotificationUtil.updateProgress(
            context,
            PROGRESS_NOTIFICATION_ID,
            title,
            0,
            indeterminate = true,
            paused = false,
            detail = message,
        )
    }

    private fun wasPaused(item: JobItem): Boolean =
        pauseRequested || interruptedId == item.id

    private fun startIfNeeded(context: Context, serviceClass: Class<*>?) {
        synchronized(stateLock) {
            if (!running.compareAndSet(false, true)) return
            val myGeneration = generation
            workerJob = scope.launch {
                var blocked = false
                try {
                    mutex.withLock {
                        while (true) {
                            if (pauseRequested) break
                            val next = queue.poll() ?: break
                            syncQueue()
                            blocked = runItem(context, next)
                            if (blocked) break
                            if (pauseRequested) break
                            if (queue.isNotEmpty()) {
                                // Entre descargas no hay ninguna activa que pausar
                                _activeJob.value = null
                                queue.peek()?.let {
                                    showWaiting(
                                        context,
                                        it.title,
                                        context.text(R.string.taolu_starts_soon),
                                    )
                                }
                                val sleepMs = computeDelayBetweenDownloadsMs()
                                delay(sleepMs)
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    // cancelAll() solicitó cortar el worker y las esperas
                } finally {
                    finishWorker(context, serviceClass, myGeneration, blocked)
                }
            }
        }
    }

    private fun finishWorker(
        context: Context,
        serviceClass: Class<*>?,
        workerGeneration: Int,
        blocked: Boolean,
    ) {
        var stopService = false
        var restart = false
        synchronized(stateLock) {
            // cancelAll() ya limpió el estado, y puede haber otro worker en marcha
            if (workerGeneration != generation) return
            val failed = _activeJob.value
            if (blocked && !pauseRequested && failed != null) {
                // YouTube sigue bloqueando: la cola queda en pausa en vez de perderse
                pausedItem = failed.copy(status = Status.QUEUED, error = null)
                pauseRequested = true
                _activeJob.value = failed.copy(status = Status.PAUSED)
                stopService = true
            } else if (pauseRequested) {
                // Si la descarga terminó justo al pausar, queda pausada la siguiente
                val paused = pausedItem ?: queue.poll()
                pausedItem = paused
                val last = _activeJob.value
                _activeJob.value =
                    (if (last != null && last.id == paused?.id) last else paused)
                        ?.copy(status = Status.PAUSED)
                if (paused == null) pauseRequested = false
            } else {
                _activeJob.value = null
            }
            running.set(false)
            if (!pauseRequested) {
                restart = !blocked && queue.isNotEmpty()
                stopService = !restart
            }
        }
        syncQueue()
        if (restart) startIfNeeded(context, serviceClass)
        if (stopService) {
            serviceClass?.let { context.stopService(Intent(context, it)) }
            NotificationUtil.cancelNotification(PROGRESS_NOTIFICATION_ID)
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

    /** Con cookies no: el cliente rápido no las admite. */
    internal fun isFastModeAvailable(context: Context): Boolean =
        !CookieManager.hasCookies(context) &&
            System.currentTimeMillis() - fastModeRejectedAtMs >= FAST_MODE_COOLDOWN_MS

    /** Si [failure] es un rechazo de YouTube, deja de usar el modo rápido por un tiempo. */
    internal fun noteFastModeFailure(failure: String) {
        if (isBotCheck(failure) || isRateLimited(failure) || isForbidden(failure)) {
            fastModeRejectedAtMs = System.currentTimeMillis()
        }
    }

    private fun savedInfo(item: JobItem): File? =
        item.quality?.let { File(it.infoJsonPath) }?.takeIf {
            it.isFile && System.currentTimeMillis() - it.lastModified() < SAVED_INFO_MAX_AGE_MS
        }

    /** Con [strict] no hay alternativas: si falta esa calidad, falla en vez de bajar otra. */
    private fun videoFormat(item: JobItem, strict: Boolean): String {
        val quality = item.quality
        if (quality == null) {
            val best = if (item.maxQuality) {
                DeviceVideoSupport.maxQualityFormat
            } else {
                "bestvideo[vcodec^=avc1][height<=1080]+bestaudio[acodec^=mp4a]"
            }
            return if (strict) {
                best
            } else {
                "$best/bestvideo[vcodec^=avc1]+bestaudio[acodec^=mp4a]/best[ext=mp4]/best"
            }
        }
        if (strict) return quality.formatSelector
        val limit = "[height<=${quality.maxHeight}]"
        val codec = if (quality.maxHeight <= 1080) "[vcodec^=avc1]" else ""
        return "${quality.formatSelector}/bestvideo$codec$limit+bestaudio[acodec^=mp4a]/best$limit/best"
    }

    private suspend fun runItem(context: Context, item: JobItem): Boolean {
        var attempt = 0
        var botCheckAttempt = 0
        var networkAttempt = 0
        var forbiddenAttempt = 0
        var lastForbiddenProgress = 0f
        var fastMode = isFastModeAvailable(context)
        var useSavedInfo = true
        var notice: String? = null
        var lastNotificationAtMs = 0L
        DownloadProgressTracker.resetStats()
        while (true) {
            if (wasPaused(item)) {
                holdPaused(item)
                return false
            }
            val notifId = item.id.hashCode()
            val outDir = File(item.outputDirPath).apply { mkdirs() }
            deleteOldSidecars(outDir)
            val sidecar = File(outDir, sidecarName(item)).apply { writeText(item.url) }

            // Conserva el progreso ya logrado: al reanudar no vuelve a 0 %
            val prep = PrepTimer(context)
            val current = latest(item).copy(
                status = Status.RUNNING,
                error = null,
                speedBytesPerSec = null,
                etaSeconds = null,
                step = prep.step,
                stepSinceMs = prep.sinceMs,
                notice = notice,
            )
            _activeJob.value = current

            showWaiting(context, current.title, context.text(R.string.taolu_status_preparing))

            val videoId = extractYouTubeVideoId(item.url)
            val poTokenResult = if (PO_TOKEN_ENABLED && videoId != null) {
                runCatching { PoTokenProviderImpl.getWebClientPoToken(videoId, context) }.getOrNull()
            } else {
                null
            }

            val infoFile = if (useSavedInfo) savedInfo(item) else null
            val request = YoutubeDLRequest(item.url).apply {
                addOption("-P", outDir.absolutePath)
                // La calidad va en el nombre: si no, bajar otra calidad diría "ya descargado"
                val qualityTag = item.quality?.let { " (${it.label})" }.orEmpty()
                addOption("-o", "%(title).170B$qualityTag [%(id)s].%(ext)s")
                infoFile?.let { addOption("--load-info-json", it.absolutePath) }
                addOption("--continue")
                addOption("--part")
                addOption("--no-mtime")
                addOption("--newline")
                addOption("--sleep-requests", "1")
                addOption("--retry-sleep", "5")
                addOption("--retry-sleep", "extractor:5")
                if (poTokenResult != null) {
                    addOption(
                        "--extractor-args",
                        "youtube:player_client=web;po_token=web.gvs+${poTokenResult.streamingPot},web.player+${poTokenResult.playerPot};visitor_data=${poTokenResult.visitorData}",
                    )
                } else if (fastMode) {
                    addOption("--extractor-args", FAST_CLIENT)
                }
                if (!fastMode) PlayerCache.apply(context, this)
                when (item.mode) {
                    Mode.VIDEO -> {
                        // En modo rápido, sin alternativas: mejor repetir que bajar en mala calidad
                        addOption("-f", videoFormat(item, strict = fastMode))
                        addOption("--merge-output-format", "mp4")
                    }

                    Mode.AUDIO_OPUS -> {
                        addOption(
                            "-f",
                            if (fastMode) "bestaudio[acodec=opus]" else "bestaudio[acodec=opus]/bestaudio",
                        )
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

            // Pausa o cancelación pedidas antes de que yt-dlp arrancara
            throwIfCancelled(item)
            if (wasPaused(item)) {
                holdPaused(item)
                return false
            }

            val failure: String = try {
                val res = YoutubeDL.getInstance().execute(request, item.id) { progress, _, line ->
                    val pct = progress.coerceIn(0f, 100f)
                    val stats = if (!line.isNullOrBlank()) {
                        DownloadProgressTracker.onProgressLine(line)
                        DownloadProgressTracker.parseLine(line)
                    } else {
                        null
                    }
                    val active = _activeJob.value
                    // Líneas tardías tras pausar o cancelar no deben pisar el estado
                    if (active != null && active.id == item.id && active.status == Status.RUNNING) {
                        val stepChanged = prep.onLine(line.orEmpty(), stats?.speedBytesPerSec != null)
                        // Tras un corte vuelve a consultar: la velocidad anterior ya no vale
                        val consulting = stepChanged && prep.step != null
                        val updated = active.copy(
                            title = if (active.title == item.url) {
                                titleFromLine(line) ?: active.title
                            } else {
                                active.title
                            },
                            progress = if (pct > 0f) pct / 100f else active.progress,
                            totalBytes = stats?.totalBytes ?: active.totalBytes,
                            downloadedBytes = stats?.downloadedBytes ?: active.downloadedBytes,
                            speedBytesPerSec = if (consulting) null else stats?.speedBytesPerSec ?: active.speedBytesPerSec,
                            etaSeconds = if (consulting) null else stats?.etaSeconds ?: active.etaSeconds,
                            step = prep.step,
                            stepSinceMs = prep.sinceMs,
                        )
                        _activeJob.value = updated
                        val newStep = prep.step
                        if (stepChanged && newStep != null) {
                            showWaiting(context, updated.title, "$newStep…")
                        }
                        // Android descarta avisos si llegan demasiado seguidos
                        val now = System.currentTimeMillis()
                        if (pct > 0f && now - lastNotificationAtMs >= NOTIFICATION_INTERVAL_MS) {
                            lastNotificationAtMs = now
                            NotificationUtil.updateProgress(
                                context,
                                PROGRESS_NOTIFICATION_ID,
                                updated.title,
                                pct.toInt(),
                                indeterminate = false,
                                paused = false,
                                detail = progressDetail(updated),
                            )
                        }
                    }
                }
                if (res.exitCode == 0) {
                    if (sidecar.exists()) sidecar.delete()
                    scanNewFiles(context, outDir, filesBefore)
                    NotificationUtil.notifyCompletedSilently(context, notifId, latest(item).title)
                    _activeJob.value = latest(item).copy(status = Status.COMPLETED, progress = 1f)
                    downloadsSinceBotCheck.incrementAndGet()
                    DownloadProgressTracker.clearLastProgressLine()
                    return false
                }
                res.out ?: "Exit code ${res.exitCode}"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                t.message ?: t::class.java.simpleName
            }

            throwIfCancelled(item)
            if (wasPaused(item)) {
                holdPaused(item)
                return false
            }

            if (!isNetworkError(failure)) {
                useSavedInfo = false
                if (!fastMode) PlayerCache.clear(context)
            }
            val cutAt = (latest(item).progress * 100).toInt()
            if (cutAt > 0) {
                notice = context.text(R.string.taolu_notice_cut, cutAt, shortReason(context, failure))
            }
            if (fastMode && !isNetworkError(failure)) {
                fastMode = false
                noteFastModeFailure(failure)
                // Se repite enseguida con el normal, salvo 429: ahí sí hay que esperar
                if (!isRateLimited(failure)) continue
            }

            // Si YouTube bloquea, la cola se detiene (true); si no, sigue con la próxima
            val stopQueue: Boolean
            val finalError: String
            when {
                isBotCheck(failure) -> {
                    if (handleBotCheck(context, item, botCheckAttempt) == RateLimitAction.RETRY) {
                        botCheckAttempt++
                        continue
                    }
                    stopQueue = true
                    finalError = context.text(R.string.taolu_fail_bot, botCheckAttempt)
                }
                isRateLimited(failure) -> {
                    if (handleRateLimit(context, item, attempt) == RateLimitAction.RETRY) {
                        attempt++
                        continue
                    }
                    stopQueue = true
                    finalError = context.text(R.string.taolu_fail_429, attempt)
                }
                isForbidden(failure) -> {
                    // Si avanzó desde el último 403, vuelve a tener todos los intentos
                    val progress = latest(item).progress
                    if (progress > lastForbiddenProgress) forbiddenAttempt = 0
                    lastForbiddenProgress = progress
                    if (handleForbidden(context, item, forbiddenAttempt) == RateLimitAction.RETRY) {
                        forbiddenAttempt++
                        continue
                    }
                    stopQueue = false
                    finalError = context.text(R.string.taolu_fail_403, forbiddenAttempt)
                }
                isNetworkError(failure) -> {
                    if (handleNetworkError(context, item, networkAttempt) == RateLimitAction.RETRY) {
                        networkAttempt++
                        continue
                    }
                    stopQueue = false
                    finalError = context.text(R.string.taolu_fail_network, networkAttempt)
                }
                else -> {
                    stopQueue = false
                    finalError = failure
                }
            }
            NotificationUtil.notifyFailedSilently(context, notifId, latest(item).title, finalError)
            _activeJob.value = latest(item).copy(status = Status.FAILED, error = finalError)
            return stopQueue
        }
    }

    /** Al cancelar, yt-dlp muere con error: no es un fallo y no debe avisarse como tal. */
    private suspend fun throwIfCancelled(item: JobItem) {
        if (!currentCoroutineContext().isActive) {
            deletePartialFiles(item)
            NotificationUtil.cancelNotification(PROGRESS_NOTIFICATION_ID)
            throw CancellationException("Descarga cancelada")
        }
    }

    /** "12.00 MB / 27.00 MB · 2.10 MB/s · 00:07", con lo que se sepa en cada momento. */
    private fun progressDetail(job: JobItem): String? {
        val parts = mutableListOf<String>()
        job.totalBytes?.let { total ->
            val done = DownloadProgressTracker.formatBytes(job.downloadedBytes ?: 0L)
            parts += "$done / ${DownloadProgressTracker.formatBytes(total)}"
        }
        job.speedBytesPerSec?.let { parts += DownloadProgressTracker.formatSpeed(it) }
        job.etaSeconds?.let { parts += DownloadProgressTracker.formatEta(it) }
        return parts.joinToString(" · ").ifEmpty { null }
    }

    /** Sigue el paso actual desde que arranca yt-dlp hasta que bajan los primeros MB. */
    private class PrepTimer(private val context: Context) {
        var step: String? = context.text(R.string.taolu_step_starting)
            private set
        var sinceMs: Long = System.currentTimeMillis()
            private set

        /** Devuelve true si [line] marca un cambio de paso. */
        fun onLine(line: String, downloading: Boolean): Boolean {
            // Ya bajaba: solo importa si yt-dlp vuelve a consultar por su cuenta
            if (step == null && !line.contains("Extracting URL")) return false
            val next = when {
                downloading -> null
                line.contains("as required by the site") -> context.text(R.string.taolu_step_waiting)
                line.startsWith("[youtube") -> context.text(R.string.taolu_step_asking)
                line.startsWith("[info]") || line.startsWith("[download]") ->
                    context.text(R.string.taolu_step_opening)
                else -> step
            }
            if (next == step) return false
            step = next
            sinceMs = System.currentTimeMillis()
            return true
        }
    }

    /** Al pegar un enlace no se sabe el nombre: sale del archivo, "Título [id].f137.mp4". */
    private fun titleFromLine(line: String?): String? {
        val path = line?.substringAfter("[download] Destination: ", "").orEmpty().trim()
        return File(path).name.substringBeforeLast(" [", "").ifBlank { null }
    }

    private fun shortReason(context: Context, failure: String): String = when {
        isForbidden(failure) -> context.text(R.string.taolu_reason_403)
        isBotCheck(failure) -> context.text(R.string.taolu_reason_bot)
        isRateLimited(failure) -> context.text(R.string.taolu_reason_429)
        isNetworkError(failure) -> context.text(R.string.taolu_reason_network)
        else -> failure.lines().lastOrNull { it.isNotBlank() }.orEmpty()
            .trim().removePrefix("ERROR: ").take(80)
    }

    private enum class RateLimitAction { RETRY, FAIL }

    internal fun isRateLimited(message: String): Boolean {
        val lower = message.lowercase()
        return lower.contains("http error 429") ||
            lower.contains("429: too many requests") ||
            lower.contains("rate-limited") ||
            lower.contains("rate limited")
    }

    internal fun isBotCheck(message: String): Boolean {
        val lower = message.lowercase()
        // "Sign in to confirm your age" es restricción de edad, no un bloqueo
        return lower.contains("not a bot") ||
            (lower.contains("sign in to confirm") && !lower.contains("your age"))
    }

    private fun isForbidden(message: String): Boolean =
        message.lowercase().contains("http error 403")

    internal fun isNetworkError(message: String): Boolean {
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
        attempt: Int,
    ): RateLimitAction {
        if (attempt >= NETWORK_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        showRetryMessage(context, item, context.text(R.string.taolu_wait_network))

        waitForValidatedNetwork(context, item, maxWaitMs = 60_000L)

        pausableDelay(item, NETWORK_RETRY_DELAYS_MS[attempt])
        return RateLimitAction.RETRY
    }

    private suspend fun waitForValidatedNetwork(context: Context, item: JobItem, maxWaitMs: Long) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < maxWaitMs && !wasPaused(item)) {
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

    private suspend fun handleRateLimit(
        context: Context,
        item: JobItem,
        attempt: Int,
    ): RateLimitAction {
        if (attempt >= RATE_LIMIT_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        val waitMs = withJitter(RATE_LIMIT_RETRY_DELAYS_MS[attempt])
        waitToRetry(context, item, context.text(R.string.taolu_wait_429, clockTime(waitMs)), waitMs)
        return RateLimitAction.RETRY
    }

    /** 403 a mitad de descarga: se pide un enlace nuevo y continúa desde donde iba. */
    private suspend fun handleForbidden(
        context: Context,
        item: JobItem,
        attempt: Int,
    ): RateLimitAction {
        // YouTube está desconfiando: las siguientes descargas se espacian más
        lastBotCheckAtMs = System.currentTimeMillis()
        downloadsSinceBotCheck.set(0)
        if (attempt >= FORBIDDEN_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        val waitMs = withJitter(FORBIDDEN_RETRY_DELAYS_MS[attempt])
        waitToRetry(context, item, context.text(R.string.taolu_wait_403, clockTime(waitMs)), waitMs)
        return RateLimitAction.RETRY
    }

    private suspend fun handleBotCheck(
        context: Context,
        item: JobItem,
        attempt: Int,
    ): RateLimitAction {
        if (attempt >= BOT_CHECK_RETRY_DELAYS_MS.size) return RateLimitAction.FAIL

        lastBotCheckAtMs = System.currentTimeMillis()
        downloadsSinceBotCheck.set(0)
        val waitMs = withJitter(BOT_CHECK_RETRY_DELAYS_MS[attempt])
        waitToRetry(context, item, context.text(R.string.taolu_wait_bot, clockTime(waitMs)), waitMs)
        return RateLimitAction.RETRY
    }

    private fun withJitter(base: Long): Long {
        val jitter = (base * 0.2).toLong()
        return base + Random.nextLong(-jitter, jitter + 1)
    }

    /** Hora a la que terminará una espera de [waitMs], por ejemplo "5:47". */
    private fun clockTime(waitMs: Long): String =
        SimpleDateFormat("h:mm", Locale.US).format(Date(System.currentTimeMillis() + waitMs))

    /** Espera [waitMs] mostrando [message]. Termina antes si el usuario pausa. */
    private suspend fun waitToRetry(
        context: Context,
        item: JobItem,
        message: String,
        waitMs: Long,
    ) {
        showRetryMessage(context, item, message)
        pausableDelay(item, waitMs)
    }

    private fun showRetryMessage(context: Context, item: JobItem, message: String) {
        val active = _activeJob.value
        if (active == null || active.id != item.id || active.status != Status.RUNNING) return
        _activeJob.value = active.copy(
            error = message,
            step = null,
            speedBytesPerSec = null,
            etaSeconds = null,
        )
        showWaiting(context, active.title, message)
    }

    private suspend fun pausableDelay(item: JobItem, waitMs: Long) {
        val end = System.currentTimeMillis() + waitMs
        while (!wasPaused(item)) {
            val left = end - System.currentTimeMillis()
            if (left <= 0L) return
            delay(left.coerceAtMost(500L))
        }
    }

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

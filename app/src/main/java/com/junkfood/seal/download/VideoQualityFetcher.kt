/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal.download

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.junkfood.seal.R
import com.taolu.app.cookies.CookieManager
import com.taolu.app.util.text
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject

/** Consulta las calidades reales de un video y guarda la respuesta para descargar con ella. */
object VideoQualityFetcher {

    private const val CACHE_TTL_MS = 60 * 60 * 1000L
    private const val OLD_FILE_MS = 24 * 60 * 60 * 1000L

    private class CachedQualities(val list: List<VideoQuality>, val atMs: Long)

    private val cache = ConcurrentHashMap<String, CachedQualities>()
    private val noteHeight = Regex("""^(\d{3,4})p""")

    /** Lista de mayor a menor. Lanza una excepción con el mensaje de yt-dlp si no se pudo. */
    suspend fun fetch(context: Context, url: String): List<VideoQuality> {
        val now = System.currentTimeMillis()
        cache[url]?.let { cached ->
            val fresh = now - cached.atMs < CACHE_TTL_MS
            if (fresh && cached.list.all { File(it.infoJsonPath).isFile }) return cached.list
        }

        val list = queryFast(context, url).ifEmpty { queryNormal(context, url) }
        if (list.isEmpty()) {
            throw IllegalStateException(context.text(R.string.taolu_qualities_none))
        }
        cache[url] = CachedQualities(list, now)
        return list
    }

    /** Lista vacía si el modo rápido no está disponible o no sirvió. */
    private suspend fun queryFast(context: Context, url: String): List<VideoQuality> {
        if (!SequentialDownloadEngine.isFastModeAvailable(context)) return emptyList()
        return try {
            query(context, url, fastMode = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message.orEmpty()
            if (SequentialDownloadEngine.isNetworkError(message)) throw e
            SequentialDownloadEngine.noteFastModeFailure(message)
            emptyList()
        }
    }

    private suspend fun queryNormal(context: Context, url: String): List<VideoQuality> =
        try {
            query(context, url, fastMode = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!SequentialDownloadEngine.isNetworkError(e.message.orEmpty())) {
                PlayerCache.clear(context)
            }
            throw e
        }

    private suspend fun query(
        context: Context,
        url: String,
        fastMode: Boolean,
    ): List<VideoQuality> = runInterruptible(Dispatchers.IO) {
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--sleep-requests", "1")
            if (fastMode) {
                addOption("--extractor-args", SequentialDownloadEngine.FAST_CLIENT)
            } else {
                PlayerCache.apply(context, this)
            }
            if (CookieManager.hasCookies(context)) {
                addOption("--cookies", CookieManager.getCookiesFile(context).absolutePath)
            }
        }
        val processId = "formats_${System.nanoTime()}"
        val res = YoutubeDL.getInstance().execute(request, processId) { _, _, _ -> }
        val info = JSONObject(res.out)
        parse(info, saveInfo(context, info.optString("id"), res.out))
    }

    private fun saveInfo(context: Context, videoId: String, json: String): File {
        val dir = File(context.cacheDir, "video_info").apply { mkdirs() }
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { if (now - it.lastModified() > OLD_FILE_MS) it.delete() }
        return File(dir, "$videoId.json").apply { writeText(json) }
    }

    private class Candidate(
        val id: String,
        val resolution: Int,
        val height: Int,
        val fps: Int?,
        val codecRank: Int,
        val playable: Boolean,
        val bitrate: Double,
        val sizeBytes: Long?,
    )

    internal fun parse(info: JSONObject, infoFile: File): List<VideoQuality> {
        val formats = info.optJSONArray("formats") ?: return emptyList()
        val videos = mutableListOf<Candidate>()
        var audioBitrate = -1.0
        var audioSize: Long? = null

        for (i in 0 until formats.length()) {
            val format = formats.optJSONObject(i) ?: continue
            val id = format.text("format_id") ?: continue
            // Con guion son variantes: audio comprimido, doblajes o reescalados
            if (id.contains("-") || format.optBoolean("has_drm")) continue
            if (format.text("protocol")?.startsWith("http") != true) continue
            val vcodec = format.text("vcodec") ?: "none"
            val acodec = format.text("acodec") ?: "none"
            val bitrate = format.optDouble("tbr", 0.0)

            if (vcodec == "none") {
                if (acodec.startsWith("mp4a") && bitrate > audioBitrate) {
                    audioBitrate = bitrate
                    audioSize = format.size()
                }
                continue
            }
            if (acodec != "none") continue
            val range = format.text("dynamic_range")
            if (range != null && range != "SDR") continue
            val (codecRank, mime) = when {
                vcodec.startsWith("avc1") -> 3 to DeviceVideoSupport.H264
                vcodec.startsWith("vp") -> 2 to DeviceVideoSupport.VP9
                vcodec.startsWith("av01") -> 1 to DeviceVideoSupport.AV1
                else -> continue
            }
            val width = format.optInt("width")
            val height = format.optInt("height")
            if (width <= 0 || height <= 0) continue
            // "1080p" como lo llama YouTube; en videos verticales la altura no sirve
            val resolution = format.text("format_note")
                ?.let { noteHeight.find(it) }?.groupValues?.get(1)?.toIntOrNull()
                ?: minOf(width, height)
            val fps = format.optDouble("fps", 0.0).toInt().takeIf { it > 0 }
            videos += Candidate(
                id = id,
                resolution = resolution,
                height = height,
                fps = fps,
                codecRank = codecRank,
                playable = DeviceVideoSupport.canPlay(mime, width, height, fps ?: 30),
                bitrate = bitrate,
                sizeBytes = format.size(),
            )
        }

        val bestFirst = compareBy<Candidate>(
            { it.playable },
            { it.codecRank },
            { it.fps ?: 0 },
            { it.bitrate },
        )
        return videos.groupBy { it.resolution }
            .toSortedMap(reverseOrder())
            .map { (resolution, options) ->
                val best = options.maxWith(bestFirst)
                VideoQuality(
                    label = "${resolution}p",
                    fps = best.fps,
                    maxHeight = best.height,
                    sizeBytes = best.sizeBytes?.let { it + (audioSize ?: 0L) },
                    formatSelector = "${best.id}+bestaudio[acodec^=mp4a]",
                    playable = best.playable,
                    videoTitle = info.text("title"),
                    infoJsonPath = infoFile.absolutePath,
                )
            }
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.size(): Long? =
        optLong("filesize").takeIf { it > 0L } ?: optLong("filesize_approx").takeIf { it > 0L }
}

/** Qué puede reproducir este celular, según sus propios decodificadores. */
internal object DeviceVideoSupport {

    const val H264 = "video/avc"
    const val VP9 = "video/x-vnd.on2.vp9"
    const val AV1 = "video/av01"

    private const val UHD_30_PIXELS_PER_SECOND = 3840L * 2160 * 30

    // Los decodificadores por software dicen aguantar 4K, pero van a tirones
    private val hardwareDecoders by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { codec ->
            !codec.isEncoder && if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                codec.isHardwareAccelerated
            } else {
                !codec.name.startsWith("OMX.google.") && !codec.name.startsWith("c2.android.")
            }
        }
    }

    fun canPlay(mime: String, width: Int, height: Int, fps: Int): Boolean {
        val long = maxOf(width, height)
        val short = minOf(width, height)
        // Hasta 1080p en H.264 lo abre cualquier celular
        if (mime == H264 && long <= 1920) return true
        return hardwareDecoders.any { codec ->
            runCatching {
                codec.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                    supports(codec.getCapabilitiesForType(mime).videoCapabilities, long, short, fps)
            }.getOrDefault(false)
        }
    }

    private fun supports(
        video: MediaCodecInfo.VideoCapabilities,
        width: Int,
        height: Int,
        fps: Int,
    ): Boolean {
        if (!video.areSizeAndRateSupported(width, height, fps.toDouble())) return false
        // Más allá de 4K a 30 fps algunos celulares prometen de más: se exige confirmación
        if (width.toLong() * height * fps <= UHD_30_PIXELS_PER_SECOND) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val target = MediaCodecInfo.VideoCapabilities.PerformancePoint(width, height, fps)
        val confirmed = video.supportedPerformancePoints.orEmpty().any { it.covers(target) }
        val measured = video.getAchievableFrameRatesFor(width, height)?.upper
        return confirmed && (measured == null || measured >= fps)
    }

    /** Formato de yt-dlp para la mejor calidad que este celular reproduce. */
    val maxQualityFormat: String by lazy {
        val audio = "+bestaudio[acodec^=mp4a]"
        val options = mutableListOf<String>()
        // Por ancho: así un video vertical de 1080x1920 no cuenta como más de 1080p
        for ((over, width, height) in listOf(Triple(2560, 3840, 2160), Triple(1920, 2560, 1440))) {
            for ((codec, mime) in listOf("vp" to VP9, "av01" to AV1)) {
                val fpsLimit = when {
                    canPlay(mime, width, height, 60) -> ""
                    canPlay(mime, width, height, 30) -> "[fps<=30]"
                    else -> continue
                }
                options += "bestvideo[width>$over][width<=$width][vcodec^=$codec]" +
                    "[dynamic_range=?SDR]$fpsLimit$audio"
            }
        }
        options += "bestvideo[vcodec^=avc1]$audio"
        options.joinToString("/")
    }
}

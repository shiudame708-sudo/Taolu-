/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.IOException
import java.io.Serializable
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class YoutubeResult(
    val id: String,
    val title: String,
    val thumbnail: String,
    val uploader: String?,
    val durationSeconds: Long?,
) : Serializable {
    val url: String
        get() = YoutubeSearch.watchUrl(id)
}

/** Una tanda de resultados. [nextPage] es la clave para pedir la siguiente, o null si no hay más. */
class YoutubePage(val results: ArrayList<YoutubeResult>, val nextPage: String?)

/** Datos de un video, tal como los escribe YouTube: "28 nov 2014". */
class VideoDetails(
    val title: String?,
    val uploader: String?,
    val date: String?,
    val views: String?,
)

/**
 * Busca videos preguntándole directo a YouTube, sin arrancar yt-dlp. Es la misma consulta que
 * hace yt-dlp por dentro; si YouTube la cambia o la rechaza, se busca con yt-dlp.
 */
object YoutubeSearch {
    private const val YT_DLP_RESULTS = 15

    private const val API = "https://www.youtube.com/youtubei/v1/"
    private const val CLIENT_VERSION = "2.20260708.00.00"
    private const val ONLY_VIDEOS = "EgIQAfABAQ=="
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/146.0.0.0 Safari/537.36"

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
    }

    private val videoIdRegex =
        Regex("""(?:[?&]v=|youtu\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})""")
    private val youtubeRegex = Regex("""^https?://(?:[\w-]+\.)*(?:youtube\.com|youtu\.be)/""")

    fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    fun isYoutube(url: String): Boolean = youtubeRegex.containsMatchIn(url.lowercase())

    /** El video de un enlace de YouTube, o null si es de otra página o no es de un video. */
    fun videoId(url: String): String? =
        if (isYoutube(url)) videoIdRegex.find(url)?.groupValues?.get(1) else null

    suspend fun search(query: String): YoutubePage {
        val direct = runInterruptible(Dispatchers.IO) {
            // Como yt-dlp, en inglés: en otro idioma YouTube puede traducir los títulos
            ask("search", "en", JSONObject().put("query", query).put("params", ONLY_VIDEOS), ::parsePage)
        }
        // Sin resultados o con error: yt-dlp lo confirma
        if (direct != null && direct.results.isNotEmpty()) return direct
        return YoutubePage(runInterruptible(Dispatchers.IO) { searchWithYtDlp(query) }, null)
    }

    /** La tanda siguiente a una búsqueda, o null si no se pudo traer. */
    suspend fun more(nextPage: String): YoutubePage? = runInterruptible(Dispatchers.IO) {
        ask("search", "en", JSONObject().put("continuation", nextPage), ::parsePage)
    }

    /**
     * Canal, fecha y vistas en el idioma de la app, o null si no se pudieron traer. Con
     * [withTitle], también el nombre original: en los demás datos YouTube puede traducirlo.
     */
    suspend fun details(videoId: String, withTitle: Boolean): VideoDetails? = coroutineScope {
        val original = if (withTitle) async { originalTitle(videoId) } else null
        val details = translatedDetails(videoId)
        val title = original?.await() ?: details?.title
        if (details == null && title == null) {
            null
        } else {
            VideoDetails(title, details?.uploader, details?.date, details?.views)
        }
    }

    private suspend fun originalTitle(videoId: String): String? = runInterruptible(Dispatchers.IO) {
        val url = "https://www.youtube.com/oembed?format=json&url=" +
            URLEncoder.encode(watchUrl(videoId), "UTF-8")
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        send(request) { JSONObject(it).text("title") }
    }

    private suspend fun translatedDetails(videoId: String): VideoDetails? = runInterruptible(Dispatchers.IO) {
        val phoneLanguage = context.inAppLanguage().resources.configuration.locales[0]
        val language = when (phoneLanguage.language) {
            "es" -> "es-419"
            "zh" -> if (phoneLanguage.country in listOf("TW", "HK")) "zh-TW" else "zh-CN"
            else -> phoneLanguage.language
        }
        ask("next", language, JSONObject().put("videoId", videoId), ::parseDetails)
    }

    private fun <T> ask(action: String, language: String, body: JSONObject, parse: (String) -> T): T? {
        val clientInfo = JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", CLIENT_VERSION)
            .put("hl", language)
        body.put("context", JSONObject().put("client", clientInfo))
        val request = Request.Builder()
            .url("$API$action?prettyPrint=false")
            .header("User-Agent", USER_AGENT)
            .header("Origin", "https://www.youtube.com")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return send(request, parse)
    }

    private fun <T> send(request: Request, parse: (String) -> T): T? =
        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) parse(response.body.string()) else null
            }
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }

    internal fun parsePage(json: String): YoutubePage {
        val root = JSONObject(json)
        val firstPage = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnSearchResultsRenderer")
            ?.optJSONObject("primaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
        val sections = firstPage.objects() + root.optJSONArray("onResponseReceivedCommands").objects()
            .flatMap {
                it.optJSONObject("appendContinuationItemsAction")?.optJSONArray("continuationItems").objects()
            }
        val results = sections
            .flatMap { it.optJSONObject("itemSectionRenderer")?.optJSONArray("contents").objects() }
            .mapNotNull { item ->
                item.optJSONObject("videoRenderer")?.let(::fromVideoRenderer)
                    ?: item.optJSONObject("lockupViewModel")?.let(::fromLockup)
            }
            .distinctBy { it.id }
            .toCollection(ArrayList())
        val nextPage = sections.firstNotNullOfOrNull { section ->
            section.optJSONObject("continuationItemRenderer")
                ?.optJSONObject("continuationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.text("token")
        }
        return YoutubePage(results, nextPage)
    }

    internal fun parseDetails(json: String): VideoDetails? {
        val sections = JSONObject(json)
            .optJSONObject("contents")
            ?.optJSONObject("twoColumnWatchNextResults")
            ?.optJSONObject("results")
            ?.optJSONObject("results")
            ?.optJSONArray("contents").objects()
        val info = sections.firstNotNullOfOrNull { it.optJSONObject("videoPrimaryInfoRenderer") }
            ?: return null
        val owner = sections.firstNotNullOfOrNull { it.optJSONObject("videoSecondaryInfoRenderer") }
            ?.optJSONObject("owner")
            ?.optJSONObject("videoOwnerRenderer")
        return VideoDetails(
            title = info.optJSONObject("title").label(),
            uploader = owner?.optJSONObject("title").label(),
            date = info.optJSONObject("dateText").label(),
            views = info.optJSONObject("viewCount")
                ?.optJSONObject("videoViewCountRenderer")
                ?.optJSONObject("viewCount").label(),
        )
    }

    private fun fromVideoRenderer(video: JSONObject): YoutubeResult? {
        val id = video.text("videoId") ?: return null
        return YoutubeResult(
            id = id,
            title = video.optJSONObject("title").label() ?: context.text(R.string.taolu_untitled),
            thumbnail = largestThumbnail(video.optJSONObject("thumbnail")?.optJSONArray("thumbnails"), id),
            uploader = video.optJSONObject("ownerText").label()
                ?: video.optJSONObject("shortBylineText").label(),
            durationSeconds = parseDuration(video.optJSONObject("lengthText").label()),
        )
    }

    /** Formato nuevo, con el que YouTube está reemplazando al anterior. */
    private fun fromLockup(video: JSONObject): YoutubeResult? {
        if (video.text("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = video.text("contentId") ?: return null
        val metadata = video.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val image = video.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
        val firstRow = metadata?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows").objects().firstOrNull()
        val badges = image?.optJSONArray("overlays").objects().flatMap { overlay ->
            overlay.optJSONObject("thumbnailBottomOverlayViewModel")?.optJSONArray("badges").objects() +
                overlay.optJSONObject("thumbnailOverlayBadgeViewModel")?.optJSONArray("thumbnailBadges").objects()
        }
        return YoutubeResult(
            id = id,
            title = metadata?.optJSONObject("title")?.text("content") ?: context.text(R.string.taolu_untitled),
            thumbnail = largestThumbnail(image?.optJSONObject("image")?.optJSONArray("sources"), id),
            uploader = firstRow?.optJSONArray("metadataParts").objects().firstOrNull()
                ?.optJSONObject("text")?.text("content"),
            durationSeconds = badges.firstNotNullOfOrNull {
                parseDuration(it.optJSONObject("thumbnailBadgeViewModel")?.text("text"))
            },
        )
    }

    private fun searchWithYtDlp(query: String): ArrayList<YoutubeResult> {
        val request =
            YoutubeDLRequest("ytsearch$YT_DLP_RESULTS:$query")
                .addOption("--flat-playlist")
                .addOption("--dump-single-json")
                .addOption("--no-warnings")
        val res = YoutubeDL.getInstance().execute(request, "search_${System.nanoTime()}") { _, _, _ -> }
        if (res.exitCode != 0) throw IllegalStateException(res.out)
        return JSONObject(res.out).optJSONArray("entries").objects()
            .mapNotNull { entry ->
                val id = entry.text("id") ?: return@mapNotNull null
                YoutubeResult(
                    id = id,
                    title = entry.text("title") ?: context.text(R.string.taolu_untitled),
                    thumbnail = entry.text("thumbnail")
                        ?: largestThumbnail(entry.optJSONArray("thumbnails"), id),
                    uploader = entry.text("uploader") ?: entry.text("channel"),
                    durationSeconds = entry.optDouble("duration").takeIf { it > 0 }?.toLong(),
                )
            }
            .distinctBy { it.id }
            .toCollection(ArrayList())
    }

    /** "4:26" o "1:02:03". Los directos no tienen duración. */
    internal fun parseDuration(text: String?): Long? {
        val parts = text?.trim()?.split(":")?.map { it.toLongOrNull() ?: return null } ?: return null
        return if (parts.size in 2..3) parts.fold(0L) { total, part -> total * 60 + part } else null
    }

    private fun largestThumbnail(thumbnails: JSONArray?, id: String): String =
        thumbnails.objects().lastOrNull()?.text("url")?.takeIf { it.startsWith("http") }
            ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    /** Los textos de YouTube vienen enteros o partidos en trozos. */
    private fun JSONObject?.label(): String? =
        this?.text("simpleText")
            ?: this?.optJSONArray("runs").objects().joinToString("") { it.optString("text") }
                .takeIf { it.isNotBlank() }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

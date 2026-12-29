/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal.download

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.taolu.app.cookies.CookieManager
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
        if (list.isEmpty()) throw IllegalStateException("YouTube no mostró calidades para este video")
        cache[url] = CachedQualities(list, now)
        return list
    }

    /** Lista vacía si el modo rápido no está disponible o no sirvió. */
    private suspend fun queryFast(context: Context, url: String): List<VideoQuality> {
        if (!Sequential

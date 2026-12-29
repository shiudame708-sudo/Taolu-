/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal.download

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Guarda la parte lenta del reto de JavaScript de YouTube para no repetirla en cada video.
 * yt-dlp ya sabe hacerlo, pero lo trae apagado; un complemento de pocas líneas lo enciende.
 */
internal object PlayerCache {

    private const val MAX_SAVED_PLAYERS = 2

    // Si una versión futura de yt-dlp cambia por dentro, no hace nada en vez de fallar
    private val PLUGIN = """
        try:
            from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
            EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
        except Exception:
            pass
    """.trimIndent() + "\n"

    fun apply(context: Context, request: YoutubeDLRequest) {
        runCatching {
            val plugins = File(context.filesDir, "ytdlp_plugins")
            val script = File(plugins, "taolu/yt_dlp_plugins/extractor/taolu_player_cache.py")
            if (!script.isFile || script.readText() != PLUGIN) {
                script.parentFile?.mkdirs()
                script.writeText(PLUGIN)
            }
            deleteOldPlayers(context)
            request.addOption("--plugin-dirs", plugins.absolutePath)
            request.addOption("--cache-dir", cacheDir(context).absolutePath)
        }
    }

    /** Por si lo guardado quedó dañado: la próxima vez se resuelve desde cero. */
    fun clear(context: Context) {
        runCatching { cacheDir(context).deleteRecursively() }
    }

    private fun cacheDir(context: Context) = File(context.cacheDir, "ytdlp_cache")

    // Cada uno pesa unos 5 MB y YouTube cambia de reproductor cada pocos días
    private fun deleteOldPlayers(context: Context) {
        File(cacheDir(context), "challenge-solver")
            .listFiles { file -> file.name.startsWith("player") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_SAVED_PLAYERS)
            ?.forEach { it.delete() }
    }
}

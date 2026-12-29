/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import android.content.Context
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException

/** Últimas búsquedas, la más reciente primero. Solo se guardan en el celular. */
object SearchHistory {
    private const val PREFS_NAME = "taolu_search_prefs"
    private const val KEY_HISTORY = "history"
    private const val MAX_ENTRIES = 30

    fun load(context: Context): List<String> =
        parse(prefs(context).getString(KEY_HISTORY, null).orEmpty())

    fun add(context: Context, query: String): List<String> =
        save(context, withQuery(load(context), query))

    fun remove(context: Context, query: String): List<String> =
        save(context, load(context) - query)

    fun clear(context: Context): List<String> = save(context, emptyList())

    /** Repetir una búsqueda la sube al principio en vez de duplicarla. */
    internal fun withQuery(history: List<String>, query: String): List<String> =
        (listOf(query) + history.filterNot { it.equals(query, ignoreCase = true) }).take(MAX_ENTRIES)

    private fun parse(json: String): List<String> = try {
        JSONArray(json).toStringList()
    } catch (e: JSONException) {
        emptyList()
    }

    private fun save(context: Context, history: List<String>): List<String> {
        prefs(context).edit().putString(KEY_HISTORY, JSONArray(history).toString()).apply()
        return history
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/** Sugerencias de YouTube mientras se escribe. Es un servicio no oficial: puede fallar. */
object SearchSuggestions {
    private const val ENDPOINT = "https://suggestqueries.google.com/complete/search"

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(4, TimeUnit.SECONDS).build()
    }

    /** Si algo falla devuelve una lista vacía: la búsqueda sigue funcionando sin sugerencias. */
    suspend fun fetch(query: String): List<String> = runInterruptible(Dispatchers.IO) {
        val url = ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("client", "firefox")
            .addQueryParameter("ds", "yt")
            .addQueryParameter("hl", Locale.getDefault().language)
            .addQueryParameter("ie", "utf-8")
            .addQueryParameter("oe", "utf-8")
            .addQueryParameter("q", query)
            .build()
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.isSuccessful) parse(response.body.string()) else emptyList()
            }
        } catch (e: IOException) {
            emptyList()
        } catch (e: JSONException) {
            emptyList()
        }
    }

    /** Respuesta: ["lo escrito", ["sugerencia 1", "sugerencia 2"], …] */
    internal fun parse(json: String): List<String> =
        JSONArray(json).optJSONArray(1)?.toStringList().orEmpty().distinct()
}

private fun JSONArray.toStringList(): List<String> =
    (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

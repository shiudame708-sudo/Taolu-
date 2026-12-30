/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

/** Una versión oficial publicada en GitHub. */
class AppVersion(
    val name: String,
    val notes: String,
    internal val apkUrl: String,
    internal val sha256: String?,
)

sealed interface UpdateState {
    /** No hay nada que mostrar. */
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    data object CheckFailed : UpdateState

    data class Available(val version: AppVersion) : UpdateState

    data class Downloading(val version: AppVersion, val percent: Int) : UpdateState

    data class DownloadFailed(val version: AppVersion) : UpdateState

    data class Ready(val version: AppVersion) : UpdateState
}

/** Busca, baja y abre la instalación de versiones nuevas de Taolu. */
object AppUpdater {
    private const val LATEST_URL =
        "https://api.github.com/repos/shiudame708-sudo/Taolu-/releases/latest"
    private const val PREFS_NAME = "taolu_updates"
    private const val KEY_CHECKS_ON_OPEN = "checks_on_open"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_POSTPONED_UNTIL = "postponed_until"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val POSTPONE_MS = 3 * 24 * 60 * 60 * 1000L

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    fun checksOnOpen(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CHECKS_ON_OPEN, true)

    fun setChecksOnOpen(context: Context, checks: Boolean) {
        prefs(context).edit().putBoolean(KEY_CHECKS_ON_OPEN, checks).apply()
    }

    /** Al abrir la app: en silencio si no hay nada nuevo o no hay internet. */
    fun checkOnOpen(context: Context) {
        val now = System.currentTimeMillis()
        val saved = prefs(context)
        if (!checksOnOpen(context) || _state.value != UpdateState.Idle) return
        if (now < saved.getLong(KEY_POSTPONED_UNTIL, 0L)) return
        if (now - saved.getLong(KEY_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return
        val appContext = context.applicationContext
        job = scope.launch {
            val found = runCatching { fetchNewer(appContext) }.getOrNull()
            if (found != null) _state.value = UpdateState.Available(found)
        }
    }

    /** Con el botón de Ajustes: siempre responde algo. */
    fun checkNow(context: Context) {
        val appContext = context.applicationContext
        job?.cancel()
        _state.value = UpdateState.Checking
        job = scope.launch {
            _state.value = try {
                fetchNewer(appContext)?.let { UpdateState.Available(it) } ?: UpdateState.UpToDate
            } catch (e: IOException) {
                UpdateState.CheckFailed
            } catch (e: JSONException) {
                UpdateState.CheckFailed
            }
        }
    }

    /** Cierra el aviso. Si había una versión nueva, no vuelve a salir solo en unos días. */
    fun dismiss(context: Context) {
        job?.cancel()
        if (_state.value is UpdateState.Available) {
            prefs(context).edit()
                .putLong(KEY_POSTPONED_UNTIL, System.currentTimeMillis() + POSTPONE_MS)
                .apply()
        }
        _state.value = UpdateState.Idle
    }

    fun download(context: Context, version: AppVersion) {
        val file = apkFile(context)
        job?.cancel()
        _state.value = UpdateState.Downloading(version, 0)
        job = scope.launch {
            _state.value = try {
                withContext(Dispatchers.IO) { save(version, file) }
                UpdateState.Ready(version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                UpdateState.DownloadFailed(version)
            }
            if (_state.value is UpdateState.Ready) install(context)
        }
    }

    /** Abre el instalador de Android, que solo acepta un APK con la misma firma. */
    fun install(context: Context) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            apkFile(context),
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun apkFile(context: Context) = File(context.cacheDir, "update/Taolu.apk")

    /** La última versión oficial si es más nueva que la instalada, o null. */
    private suspend fun fetchNewer(context: Context): AppVersion? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .build()
        val json = client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body.string()
                // Todavía no hay ninguna versión oficial
                response.code == 404 -> null
                else -> throw IOException("HTTP ${response.code}")
            }
        }
        prefs(context).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        val latest = json?.let { parse(it) }
        // La que ya se instaló no hace falta guardarla
        if (latest == null) apkFile(context).delete()
        latest?.takeIf { isNewer(it.name, installedVersion(context)) }
    }

    internal fun parse(json: String): AppVersion? {
        val release = JSONObject(json)
        val assets = release.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") }
            ?: return null
        return AppVersion(
            name = release.getString("tag_name").removePrefix("v"),
            notes = if (release.isNull("body")) "" else release.optString("body").trim(),
            apkUrl = apk.getString("browser_download_url"),
            sha256 = apk.optString("digest").substringAfter("sha256:", "").ifEmpty { null },
        )
    }

    /** "1.0.1" es más nueva que "1.0.0", y también que su propia versión de prueba. */
    internal fun isNewer(latest: String, installed: String): Boolean {
        val new = numbers(latest)
        val old = numbers(installed)
        for (i in 0 until maxOf(new.size, old.size)) {
            val difference = new.getOrElse(i) { 0 } - old.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return '-' in installed && '-' !in latest
    }

    private fun numbers(version: String): List<Int> =
        version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    private suspend fun save(version: AppVersion, file: File) {
        file.parentFile?.mkdirs()
        val hash = MessageDigest.getInstance("SHA-256")
        val request = Request.Builder().url(version.apkUrl).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val total = response.body.contentLength()
            var done = 0L
            response.body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        hash.update(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            _state.value =
                                UpdateState.Downloading(version, (done * 100 / total).toInt())
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("Descarga incompleta")
        }
        val sha256 = hash.digest().joinToString("") { "%02x".format(it) }
        if (version.sha256 != null && !version.sha256.equals(sha256, ignoreCase = true)) {
            file.delete()
            throw IOException("El APK llegó dañado")
        }
    }
}

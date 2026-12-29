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
    // Si YouTube rechaza el modo rápido, no se vu

/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.download.VideoQuality
import com.junkfood.seal.util.findURLsFromString
import com.taolu.app.ui.component.SheetVideo
import com.taolu.app.ui.component.VideoSheet
import com.taolu.app.ui.theme.TaoluTheme
import com.taolu.app.util.StorageManager
import com.taolu.app.util.YoutubeSearch
import com.taolu.app.util.inAppLanguage
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Recibe un enlace compartido y muestra la ficha del video encima de la app de donde viene. */
class QuickDownloadActivity : ComponentActivity() {

    private var video by mutableStateOf<SheetVideo?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.inAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        receive(intent)

        setContent {
            TaoluTheme {
                // Si la app estaba cerrada, yt-dlp todavía está arrancando
                var isReady by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            YoutubeDL.init(applicationContext)
                            FFmpeg.init(applicationContext)
                        }
                    }
                    isReady = true
                }
                video?.let { shared ->
                    VideoSheet(
                        video = shared,
                        onDownload = { mode, quality, title -> download(shared, mode, quality, title) },
                        onDismiss = { finish() },
                        enabled = isReady,
                    )
                }
            }
        }
    }

    /** Se compartió otro enlace con la ficha todavía abierta. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Android 8.0 cierra la app si una ventana transparente pide girar la pantalla. */
    override fun setRequestedOrientation(requestedOrientation: Int) {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.O) {
            super.setRequestedOrientation(requestedOrientation)
        }
    }

    private fun receive(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        val url = findURLsFromString(text.orEmpty(), firstMatchOnly = true).firstOrNull()
        val id = url?.let { YoutubeSearch.videoId(it) }
        when {
            url == null -> close(R.string.taolu_share_no_link)
            id == null && YoutubeSearch.isYoutube(url) ->
                close(R.string.taolu_share_not_video)
            !StorageManager.hasStoragePermission(this) -> {
                startActivity(Intent(this, MainActivity::class.java))
                close(R.string.taolu_share_needs_permission)
            }
            // Solo el video: el enlace puede traer pegada la lista donde estaba
            else -> video = SheetVideo(url = id?.let { YoutubeSearch.watchUrl(it) } ?: url, id = id)
        }
    }

    private fun close(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun download(
        shared: SheetVideo,
        mode: SequentialDownloadEngine.Mode,
        quality: VideoQuality?,
        title: String?,
    ) {
        SequentialDownloadEngine.enqueue(
            context = this,
            url = shared.url,
            mode = mode,
            title = title ?: shared.url,
            serviceClass = DownloadService::class.java,
            quality = quality,
            maxQuality = quality == null,
        )
        Toast.makeText(this, R.string.taolu_added_to_queue, Toast.LENGTH_SHORT).show()
        finish()
    }
}

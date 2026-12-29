/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.AsyncImage
import com.junkfood.seal.R
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.Finish
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.labelOnMetal
import com.taolu.app.ui.theme.paintedBackground

/** Miniatura con ▶. El reproductor de YouTube solo se carga al tocarla. */
@Composable
internal fun VideoPreview(videoId: String, thumbnail: String, modifier: Modifier = Modifier) {
    var isPlaying by remember(videoId) { mutableStateOf(false) }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) {
            YoutubePlayer(videoId)
        } else {
            AsyncImage(
                model = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clickable { isPlaying = true },
            )
            val isFlat = TaoluColors.finishOf(ColorPart.BUTTONS) == Finish.FLAT
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.taolu_play_video),
                modifier =
                    Modifier.paintedBackground(ColorPart.BUTTONS, CircleShape)
                        .clickable { isPlaying = true }
                        .padding(8.dp)
                        .size(36.dp),
                tint =
                    if (isFlat) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        labelOnMetal(ColorPart.BUTTONS)
                    },
            )
        }
    }
}

@Composable
private fun YoutubePlayer(videoId: String) {
    val context = LocalContext.current
    val fullscreen = remember(videoId) { FullscreenClient(context.findActivity()) }
    val webView = remember(videoId) { createPlayer(context, videoId, fullscreen) }

    // Al salir de la app el video se pausa
    LifecycleResumeEffect(webView) {
        webView.onResume()
        onPauseOrDispose { webView.onPause() }
    }

    AndroidView(
        factory = { webView },
        modifier = Modifier.fillMaxSize(),
        onRelease = {
            fullscreen.onHideCustomView()
            it.stopLoading()
            it.destroy()
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun createPlayer(context: Context, videoId: String, fullscreen: WebChromeClient): WebView =
    WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.BLACK)
        keepScreenOn = true
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        // Ya se tocó ▶ en la miniatura: que no haya que tocarlo otra vez
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = fullscreen
        webViewClient = object : WebViewClient() {
            /** Los enlaces que se toquen ("Ver en YouTube") se abren fuera de la app. */
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.hasGesture()) return false
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                return true
            }
        }
        // YouTube exige saber qué app muestra el video; sin esto responde "Error 153"
        loadUrl(
            "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0",
            mapOf("Referer" to "https://${context.packageName}"),
        )
    }

/** Abre el video a pantalla completa y acostado cuando se toca el botón del reproductor. */
private class FullscreenClient(private val activity: Activity?) : WebChromeClient() {
    private var dialog: Dialog? = null

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        if (activity == null || dialog != null) {
            callback.onCustomViewHidden()
            return
        }
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen).apply {
            setContentView(view)
            // Llega aquí con el botón del reproductor y con el de atrás del celular
            setOnDismissListener {
                dialog = null
                (view.parent as? ViewGroup)?.removeView(view)
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                callback.onCustomViewHidden()
            }
            window?.let { window ->
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, view).apply {
                    systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            show()
        }
    }

    override fun onHideCustomView() {
        dialog?.dismiss()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

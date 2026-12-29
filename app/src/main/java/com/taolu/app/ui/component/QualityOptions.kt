/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.download.VideoQuality
import com.junkfood.seal.download.VideoQualityFetcher
import com.junkfood.seal.util.DownloadProgressTracker
import com.taolu.app.util.text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Calidades reales del video. La consulta se cancela sola si se cierra la ventana. */
@Composable
internal fun QualityOptions(
    title: String,
    url: String,
    onPick: (VideoQuality) -> Unit,
    onMax: () -> Unit,
) {
    val context = LocalContext.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    var qualities by remember(url) { mutableStateOf<List<VideoQuality>?>(null) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var seconds by remember(url) { mutableIntStateOf(0) }

    LaunchedEffect(url, attempt) {
        error = null
        seconds = 0
        val counter = launch {
            while (true) {
                delay(1_000L)
                seconds++
            }
        }
        try {
            qualities = VideoQualityFetcher.fetch(context.applicationContext, url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.toQualityMessage(context)
        } finally {
            counter.cancel()
        }
    }

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val currentQualities = qualities
        val currentError = error
        when {
            currentQualities != null ->
                currentQualities.forEach { quality ->
                    QualityRow(quality = quality, onClick = { onPick(quality) })
                }
            currentError != null -> {
                Text(
                    text = currentError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { attempt++ }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.taolu_retry))
                }
                TextButton(onClick = onMax) { Text(stringResource(R.string.taolu_add_max)) }
            }
            else -> {
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.taolu_searching_qualities, seconds),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onMax) { Text(stringResource(R.string.taolu_dont_wait_max)) }
            }
        }
    }
}

@Composable
private fun QualityRow(quality: VideoQuality, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fps = quality.fps?.takeIf { it > 30 }?.let { " · $it fps" }.orEmpty()
            Column(modifier = Modifier.weight(1f)) {
                Text(text = quality.label + fps, style = MaterialTheme.typography.titleSmall)
                if (!quality.playable) {
                    Text(
                        text = stringResource(R.string.taolu_not_playable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Text(
                text = quality.sizeBytes?.let { DownloadProgressTracker.formatBytes(it) }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun Exception.toQualityMessage(context: Context): String {
    val text = message.orEmpty()
    return when {
        SequentialDownloadEngine.isBotCheck(text) || SequentialDownloadEngine.isRateLimited(text) ->
            context.text(R.string.taolu_qualities_throttled)
        SequentialDownloadEngine.isNetworkError(text) -> context.text(R.string.taolu_no_connection)
        else -> {
            val detail = text.lines().lastOrNull { it.isNotBlank() }?.trim()
            val failed = context.text(R.string.taolu_qualities_failed)
            if (detail == null) failed else "$failed\n$detail"
        }
    }
}

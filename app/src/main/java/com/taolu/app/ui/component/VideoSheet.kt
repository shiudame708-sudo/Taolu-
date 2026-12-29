/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.download.VideoQuality
import com.taolu.app.util.VideoDetails
import com.taolu.app.util.YoutubeSearch
import java.util.Locale

/** Lo que se sabe de un video al abrir su ficha. Desde un enlace compartido, solo [url] e [id]. */
internal data class SheetVideo(
    val url: String,
    val id: String?,
    val title: String? = null,
    val uploader: String? = null,
    val durationSeconds: Long? = null,
    val thumbnail: String? = null,
)

/** Ficha de un video: vista previa, datos y botones de descarga. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSheet(
    video: SheetVideo,
    onDownload: (SequentialDownloadEngine.Mode, VideoQuality?, title: String?) -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    var choosingQuality by remember(video.url) { mutableStateOf(false) }
    var isLoading by remember(video.id) { mutableStateOf(video.id != null) }
    val details by produceState<VideoDetails?>(initialValue = null, video.id) {
        value = video.id?.let { YoutubeSearch.details(it) }
        isLoading = false
    }
    val title = video.title ?: details?.title
    val shownTitle = title ?: if (isLoading) stringResource(R.string.taolu_loading) else video.url

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        if (video.id != null) {
            VideoPreview(
                videoId = video.id,
                thumbnail = video.thumbnail ?: "https://i.ytimg.com/vi/${video.id}/hqdefault.jpg",
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            )
        }
        if (choosingQuality) {
            QualityOptions(
                title = shownTitle,
                url = video.url,
                onPick = { onDownload(SequentialDownloadEngine.Mode.VIDEO, it, title ?: it.videoTitle) },
                onMax = { onDownload(SequentialDownloadEngine.Mode.VIDEO, null, title) },
            )
        } else {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VideoInfo(
                    title = shownTitle,
                    uploader = video.uploader ?: details?.uploader,
                    facts = listOfNotNull(
                        video.durationSeconds?.let { formatDuration(it) },
                        details?.date,
                        details?.views,
                    ),
                )
                Button(
                    onClick = { onDownload(SequentialDownloadEngine.Mode.VIDEO, null, title) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(stringResource(R.string.taolu_max_quality))
                }
                OutlinedButton(
                    onClick = { choosingQuality = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(stringResource(R.string.taolu_see_qualities))
                }
                Button(
                    onClick = { onDownload(SequentialDownloadEngine.Mode.AUDIO_OPUS, null, title) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    shape = MaterialTheme.shapes.large,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                ) {
                    Text(stringResource(R.string.taolu_download_audio))
                }
            }
        }
    }
}

/** Nombre, canal y "03:52 · 28 nov 2014 · 1.234 vistas". */
@Composable
private fun VideoInfo(title: String, uploader: String?, facts: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (uploader != null) {
            Text(
                text = uploader,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = facts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

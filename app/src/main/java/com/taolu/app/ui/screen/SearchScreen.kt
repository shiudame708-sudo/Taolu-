/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.download.SequentialDownloadViewModel
import com.junkfood.seal.download.VideoQuality
import com.taolu.app.ui.component.QualityOptions
import com.taolu.app.util.text

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SequentialDownloadViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var url by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(SequentialDownloadEngine.Mode.VIDEO) }
    var qualityUrl by remember { mutableStateOf<String?>(null) }
    val activeJob by viewModel.activeJob.collectAsState()

    val trimmedUrl = url.trim()
    val isValidUrl = trimmedUrl.isNotEmpty() &&
        (trimmedUrl.startsWith("http://", ignoreCase = true) ||
            trimmedUrl.startsWith("https://", ignoreCase = true))
    val isVideo = selectedMode == SequentialDownloadEngine.Mode.VIDEO

    fun ifValidUrl(action: () -> Unit) {
        if (isValidUrl) {
            action()
        } else {
            Toast.makeText(context, context.text(R.string.taolu_invalid_url), Toast.LENGTH_SHORT).show()
        }
    }

    fun download(link: String, quality: VideoQuality? = null) {
        viewModel.enqueue(
            context = context,
            url = link,
            mode = selectedMode,
            title = quality?.videoTitle,
            quality = quality,
            // Sin una calidad elegida, baja la más alta que el celular reproduzca
            maxQuality = quality == null,
        )
        Toast.makeText(context, context.text(R.string.taolu_added_to_queue), Toast.LENGTH_SHORT).show()
        url = ""
        qualityUrl = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_search),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.taolu_youtube_url)) },
            placeholder = { Text("https://youtu.be/...") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                focusedLabelColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilterChip(
                selected = selectedMode == SequentialDownloadEngine.Mode.VIDEO,
                onClick = { selectedMode = SequentialDownloadEngine.Mode.VIDEO },
                label = {
                    Text(
                        text = stringResource(R.string.taolu_video),
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
            FilterChip(
                selected = selectedMode == SequentialDownloadEngine.Mode.AUDIO_OPUS,
                onClick = { selectedMode = SequentialDownloadEngine.Mode.AUDIO_OPUS },
                label = {
                    Text(
                        text = stringResource(R.string.taolu_audio) + " (Opus)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            )
        }

        Button(
            onClick = { ifValidUrl { download(trimmedUrl) } },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = MaterialTheme.shapes.large,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text(
                text = stringResource(
                    if (isVideo) R.string.taolu_max_quality else R.string.taolu_download_audio,
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        if (isVideo) {
            OutlinedButton(
                onClick = { ifValidUrl { qualityUrl = trimmedUrl } },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(
                    text = stringResource(R.string.taolu_see_qualities),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            val statusText = activeJob?.let { job ->
                val pct = (job.progress * 100).toInt().coerceIn(0, 100)
                val status = stringResource(job.status.labelRes)
                when (job.status) {
                    SequentialDownloadEngine.Status.RUNNING,
                    SequentialDownloadEngine.Status.PAUSED -> "$status: ${job.title} $pct%"
                    else -> "$status: ${job.title}"
                }
            } ?: stringResource(R.string.taolu_no_active_downloads)

            Text(
                text = statusText,
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = if (activeJob != null) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }

    qualityUrl?.let { link ->
        ModalBottomSheet(
            onDismissRequest = { qualityUrl = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            QualityOptions(
                title = stringResource(R.string.taolu_choose_quality),
                url = link,
                onPick = { download(link, it) },
                onMax = { download(link) },
            )
        }
    }
}

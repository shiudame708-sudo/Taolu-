/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.download.SequentialDownloadViewModel
import com.junkfood.seal.util.DownloadProgressTracker
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.component.TaoluCard
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.fileNameColor
import com.taolu.app.ui.theme.metallic
import kotlinx.coroutines.delay

@Composable
fun QueueScreen(viewModel: SequentialDownloadViewModel) {
    val context = LocalContext.current
    val activeJob by viewModel.activeJob.collectAsState()
    val pendingJobs by viewModel.pendingJobs.collectAsState()

    val hasActive = activeJob != null
    val isPaused = activeJob?.status == SequentialDownloadEngine.Status.PAUSED
    val hasAny = hasActive || pendingJobs.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isPaused) {
                OutlinedButton(
                    onClick = { viewModel.pauseActive(context) },
                    enabled = hasActive,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.taolu_pause))
                }
            } else {
                TaoluButton(
                    onClick = { viewModel.resumeQueue(context) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.taolu_resume))
                }
            }
            OutlinedButton(
                onClick = { viewModel.cancelAll(context) },
                enabled = hasAny,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = stringResource(R.string.taolu_cancel_all))
            }
        }

        if (!hasAny) {
            Text(
                text = stringResource(R.string.taolu_queue_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                activeJob?.let { job ->
                    item(key = "active_${job.id}") {
                        JobCard(job = job, isActive = true)
                    }
                }
                items(pendingJobs, key = { it.id }) { job ->
                    JobCard(job = job, isActive = false)
                }
            }
        }
    }
}

@Composable
private fun JobCard(
    job: SequentialDownloadEngine.JobItem,
    isActive: Boolean,
) {
    TaoluCard(shape = MaterialTheme.shapes.medium) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = job.title,
                modifier = Modifier.metallic(ColorPart.FILE_NAMES),
                color = fileNameColor(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = job.step?.takeIf { isActive && isPreparing(job) }?.let { stepLabel(it, job.stepSinceMs) }
                    ?: statusLabel(job, isActive),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isActive) {
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { job.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val details = detailsLabel(job)
                if (details.isNotEmpty()) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                job.notice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                job.error?.takeIf { it.isNotBlank() }?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun isPreparing(job: SequentialDownloadEngine.JobItem): Boolean =
    job.status == SequentialDownloadEngine.Status.RUNNING && job.speedBytesPerSec == null

/** "Consultando YouTube… 12 s", contando segundo a segundo. */
@Composable
private fun stepLabel(step: String, sinceMs: Long): String {
    var now by remember(sinceMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sinceMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    return "$step… ${((now - sinceMs) / 1_000L).coerceAtLeast(0L)} s"
}

@Composable
private fun statusLabel(
    job: SequentialDownloadEngine.JobItem,
    isActive: Boolean,
): String {
    val status = stringResource(job.status.labelRes)
    if (job.status != SequentialDownloadEngine.Status.RUNNING || !isActive) return status
    return when {
        job.error != null -> stringResource(R.string.taolu_status_waiting_retry)
        // Sin velocidad todavía: yt-dlp está pidiendo los datos del video
        job.speedBytesPerSec == null -> stringResource(R.string.taolu_status_preparing)
        else -> "$status ${(job.progress * 100).toInt().coerceIn(0, 100)}%"
    }
}

internal val SequentialDownloadEngine.Status.labelRes: Int
    get() = when (this) {
        SequentialDownloadEngine.Status.QUEUED -> R.string.taolu_status_queued
        SequentialDownloadEngine.Status.RUNNING -> R.string.taolu_status_downloading
        SequentialDownloadEngine.Status.PAUSED -> R.string.taolu_status_paused
        SequentialDownloadEngine.Status.COMPLETED -> R.string.taolu_status_completed
        SequentialDownloadEngine.Status.FAILED -> R.string.taolu_status_failed
        SequentialDownloadEngine.Status.CANCELLED -> R.string.taolu_status_cancelled
    }

private fun detailsLabel(job: SequentialDownloadEngine.JobItem): String {
    val parts = mutableListOf<String>()

    val total = job.totalBytes
    val downloaded = job.downloadedBytes
    if (total != null && total > 0L) {
        val dl = downloaded ?: ((total * job.progress).toLong())
        parts += "${DownloadProgressTracker.formatBytes(dl)} / ${DownloadProgressTracker.formatBytes(total)}"
    } else if (downloaded != null && downloaded > 0L) {
        parts += DownloadProgressTracker.formatBytes(downloaded)
    }

    job.speedBytesPerSec?.takeIf { it > 0L }?.let {
        parts += DownloadProgressTracker.formatSpeed(it)
    }

    job.etaSeconds?.takeIf { it >= 0L }?.let {
        parts += "ETA ${DownloadProgressTracker.formatEta(it)}"
    }

    return parts.joinToString(" · ")
}

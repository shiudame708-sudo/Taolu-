/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.download.SequentialDownloadEngine
import com.taolu.app.util.AppUpdater
import com.taolu.app.util.UpdateState

/** Aviso de versión nueva. Lleva la descarga y abre el instalador al terminar. */
@Composable
fun UpdateDialog() {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val current = state
    if (current == UpdateState.Idle) return

    val dismiss = { AppUpdater.dismiss(context) }
    val version = when (current) {
        is UpdateState.Available -> current.version
        is UpdateState.Downloading -> current.version
        is UpdateState.DownloadFailed -> current.version
        is UpdateState.Ready -> current.version
        else -> null
    }

    TaoluDialog(
        // Tocar afuera por accidente no debe cortar la descarga
        onDismissRequest = { if (current !is UpdateState.Downloading) dismiss() },
        title = {
            Text(
                if (version == null) {
                    stringResource(R.string.taolu_update)
                } else {
                    stringResource(R.string.taolu_update_available, version.name)
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (current) {
                    is UpdateState.Available -> AvailableText(current.version.notes)
                    is UpdateState.Downloading -> {
                        Text(stringResource(R.string.taolu_status_downloading) + " ${current.percent}%")
                        LinearProgressIndicator(
                            progress = { current.percent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is UpdateState.DownloadFailed -> Text(stringResource(R.string.taolu_update_download_failed))
                    is UpdateState.Ready -> Text(stringResource(R.string.taolu_update_ready))
                    UpdateState.Checking -> Text(stringResource(R.string.taolu_update_checking))
                    UpdateState.UpToDate -> Text(stringResource(R.string.taolu_update_none))
                    UpdateState.CheckFailed -> Text(stringResource(R.string.taolu_update_check_failed))
                    UpdateState.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (current) {
                is UpdateState.Available ->
                    DialogButton(R.string.taolu_update_action) {
                        AppUpdater.download(context, current.version)
                    }
                is UpdateState.DownloadFailed ->
                    DialogButton(R.string.taolu_retry) { AppUpdater.download(context, current.version) }
                is UpdateState.Ready ->
                    DialogButton(R.string.taolu_update_install) { AppUpdater.install(context) }
                UpdateState.CheckFailed ->
                    DialogButton(R.string.taolu_retry) { AppUpdater.checkNow(context) }
                UpdateState.UpToDate -> DialogButton(R.string.taolu_done, dismiss)
                else -> Unit
            }
        },
        dismissButton = {
            if (current != UpdateState.UpToDate) {
                OutlinedButton(onClick = dismiss, shape = MaterialTheme.shapes.medium) {
                    Text(
                        stringResource(
                            if (current is UpdateState.Available) {
                                R.string.taolu_not_now
                            } else {
                                R.string.taolu_cancel
                            },
                        ),
                    )
                }
            }
        },
    )
}

@Composable
private fun AvailableText(notes: String) {
    val activeJob by SequentialDownloadEngine.activeJob.collectAsState()

    if (notes.isNotEmpty()) Text(notes)
    Text(stringResource(R.string.taolu_update_keeps_data))
    if (activeJob != null) {
        Text(
            text = stringResource(R.string.taolu_update_cuts_downloads),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun DialogButton(labelRes: Int, onClick: () -> Unit) {
    TaoluButton(onClick = onClick, shape = MaterialTheme.shapes.medium) {
        Text(stringResource(labelRes))
    }
}

/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.taolu.app.cookies.CookieManager
import com.taolu.app.cookies.CookiesScreen
import com.taolu.app.ui.component.LanguageList
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.component.TaoluCard
import com.taolu.app.ui.component.TaoluDialog
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.ColorThemes
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.metallic
import com.taolu.app.util.AppLanguages
import com.taolu.app.util.AppUpdater
import com.taolu.app.util.StorageManager
import com.taolu.app.util.text
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onOpenGuide: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showColors by rememberSaveable { mutableStateOf(false) }
    var showCookies by remember { mutableStateOf(false) }
    var cookiesTick by remember { mutableStateOf(0) }
    var dirTick by remember { mutableStateOf(0) }
    var choosingLanguage by remember { mutableStateOf(false) }
    var checksOnOpen by remember { mutableStateOf(AppUpdater.checksOnOpen(context)) }
    var asksBeforeDelete by remember { mutableStateOf(StorageManager.asksBeforeDelete(context)) }

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val path = uriToPath(uri)
            if (path == null) {
                showMessage(context.text(R.string.taolu_folder_unusable))
            } else {
                StorageManager.setCustomAudioDir(context, path)
                dirTick++
                showMessage(context.text(R.string.taolu_audio_folder_saved))
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val path = uriToPath(uri)
            if (path == null) {
                showMessage(context.text(R.string.taolu_folder_unusable))
            } else {
                StorageManager.setCustomVideoDir(context, path)
                dirTick++
                showMessage(context.text(R.string.taolu_video_folder_saved))
            }
        }
    }

    if (showCookies) {
        CookiesScreen(
            onDone = {
                showCookies = false
                cookiesTick++
            },
            modifier = modifier,
        )
        return
    }

    if (showColors) {
        ColorsScreen(onDone = { showColors = false }, modifier = modifier)
        return
    }

    if (choosingLanguage) LanguageDialog(onDismiss = { choosingLanguage = false })

    val hasCookies = remember(cookiesTick) { CookieManager.hasCookies(context) }
    val audioDir = remember(dirTick) { StorageManager.getAudioDir(context) }
    val videoDir = remember(dirTick) { StorageManager.getVideoDir(context) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.metallic(ColorPart.TITLES),
                color = TaoluColors.of(ColorPart.TITLES),
            )

            // Instrucciones
            TaoluCard(onClick = onOpenGuide) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_guide),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.taolu_guide_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = onOpenGuide, shape = MaterialTheme.shapes.large) {
                        Text(
                            text = stringResource(R.string.taolu_guide_open),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Idioma
            TaoluCard {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_language),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = AppLanguages.chosen()?.let { AppLanguages.nameOf(it) }
                                ?: stringResource(R.string.taolu_language_system),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.metallic(ColorPart.DETAILS),
                            color = TaoluColors.of(ColorPart.DETAILS),
                        )
                    }
                    OutlinedButton(
                        onClick = { choosingLanguage = true },
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_change),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Colores
            TaoluCard {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_colors),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(
                                ColorThemes.find { TaoluColors.isUsing(it) }?.labelRes
                                    ?: R.string.taolu_theme_custom,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.metallic(ColorPart.DETAILS),
                            color = TaoluColors.of(ColorPart.DETAILS),
                        )
                    }
                    OutlinedButton(
                        onClick = { showColors = true },
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_change),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Cookies
            TaoluCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.taolu_cookies_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            if (hasCookies) R.string.taolu_cookies_saved else R.string.taolu_cookies_none,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasCookies) TaoluColors.of(ColorPart.DETAILS)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TaoluButton(
                            onClick = { showCookies = true },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(stringResource(R.string.taolu_cookies_setup), style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = {
                                CookieManager.clearCookies(context)
                                cookiesTick++
                                showMessage(context.text(R.string.taolu_cookies_cleared))
                            },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(stringResource(R.string.taolu_cookies_clear), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Carpeta de Audio
            TaoluCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.taolu_audio_folder),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = audioDir.absolutePath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.taolu_folder_local_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TaoluButton(
                            onClick = { audioPicker.launch(null) },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(stringResource(R.string.taolu_folder_choose), style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = {
                                StorageManager.setCustomAudioDir(context, null)
                                dirTick++
                                showMessage(context.text(R.string.taolu_folder_was_reset))
                            },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(stringResource(R.string.taolu_folder_reset), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Carpeta de Video
            TaoluCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.taolu_video_folder),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = videoDir.absolutePath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.taolu_folder_local_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TaoluButton(
                            onClick = { videoPicker.launch(null) },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(stringResource(R.string.taolu_folder_choose), style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = {
                                StorageManager.setCustomVideoDir(context, null)
                                dirTick++
                                showMessage(context.text(R.string.taolu_folder_was_reset))
                            },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Text(stringResource(R.string.taolu_folder_reset), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Biblioteca
            TaoluCard {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_ask_before_delete),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.taolu_ask_before_delete_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = asksBeforeDelete,
                        onCheckedChange = { ask ->
                            asksBeforeDelete = ask
                            StorageManager.setAsksBeforeDelete(context, ask)
                        },
                    )
                }
            }

            // Versión
            TaoluCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.taolu_version, AppUpdater.installedVersion(context)),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_update_on_open),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(
                            checked = checksOnOpen,
                            onCheckedChange = { checks ->
                                checksOnOpen = checks
                                AppUpdater.setChecksOnOpen(context, checks)
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = { AppUpdater.checkNow(context) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text(
                            text = stringResource(R.string.taolu_update_check),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageDialog(onDismiss: () -> Unit) {
    TaoluDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.taolu_language)) },
        text = {
            LanguageList(
                onChoose = { locale ->
                    onDismiss()
                    AppLanguages.choose(locale)
                },
            )
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss, shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.taolu_cancel))
            }
        },
    )
}

private fun uriToPath(treeUri: Uri): String? {
    return try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val split = docId.split(":", limit = 2)
        val volume = split[0]
        val relativePath = if (split.size > 1) split[1] else ""
        val base = if (volume.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/$volume"
        }
        val path = if (relativePath.isEmpty()) base else "$base/$relativePath"
        val dir = File(path)
        if (!dir.exists() && !dir.mkdirs()) null else dir.absolutePath
    } catch (_: Throwable) {
        null
    }
}

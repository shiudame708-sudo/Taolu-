/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.junkfood.seal.R
import com.junkfood.seal.util.DownloadProgressTracker
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.component.TaoluCard
import com.taolu.app.ui.component.TaoluDialog
import com.taolu.app.ui.component.TaoluMenu
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.fileNameColor
import com.taolu.app.ui.theme.metallic
import com.taolu.app.util.RenameUtil
import com.taolu.app.util.StorageManager
import com.taolu.app.util.countText
import com.taolu.app.util.text
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DRIVE_PACKAGE = "com.google.android.apps.docs"

private data class FileItem(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
)

// Calidad ya leída de cada video, para no abrir el archivo en cada desplazamiento
private val qualityCache = ConcurrentHashMap<String, String>()
private val STANDARD_QUALITIES = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(LibraryTab.AUDIO) }
    var refreshTick by remember { mutableStateOf(0) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(LibrarySort.NAME_AZ) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var markedPaths by remember { mutableStateOf(emptySet<String>()) }
    var pendingDelete by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val allFiles by produceState<List<FileItem>?>(
        initialValue = null,
        selectedTab,
        refreshTick,
    ) {
        value = withContext(Dispatchers.IO) {
            val dir = when (selectedTab) {
                LibraryTab.AUDIO -> StorageManager.getAudioDir(context)
                LibraryTab.VIDEO -> StorageManager.getVideoDir(context)
            }
            dir.listFiles { f ->
                f.isFile && !f.name.startsWith(".") && !f.name.endsWith(".part")
            }?.map { f ->
                FileItem(
                    path = f.absolutePath,
                    name = f.name,
                    sizeBytes = f.length(),
                    lastModified = f.lastModified(),
                )
            }.orEmpty()
        }
    }

    val files = remember(allFiles, searchQuery, sortMode) {
        val source = allFiles ?: return@remember emptyList()
        val filtered = if (searchQuery.isBlank()) source
        else source.filter { it.name.contains(searchQuery, ignoreCase = true) }

        when (sortMode) {
            LibrarySort.NAME_AZ -> filtered.sortedBy { it.name.lowercase() }
            LibrarySort.NAME_ZA -> filtered.sortedByDescending { it.name.lowercase() }
            LibrarySort.NEWEST -> filtered.sortedByDescending { it.lastModified }
            LibrarySort.OLDEST -> filtered.sortedBy { it.lastModified }
            LibrarySort.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            LibrarySort.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
        }
    }

    // Solo cuentan los que están a la vista: nunca se borra algo oculto por la búsqueda
    val markedFiles = files.filter { it.path in markedPaths }
    val selecting = markedFiles.isNotEmpty()

    fun toggleMark(item: FileItem) {
        markedPaths = if (item.path in markedPaths) markedPaths - item.path else markedPaths + item.path
    }

    BackHandler(enabled = selecting) { markedPaths = emptySet() }

    fun deleteFiles(targets: List<FileItem>) {
        scope.launch {
            val failed = withContext(Dispatchers.IO) {
                targets.count { target ->
                    val file = File(target.path)
                    !file.delete() && file.exists()
                }
            }
            if (failed > 0) {
                Toast.makeText(context, context.text(R.string.taolu_delete_failed, failed), Toast.LENGTH_SHORT).show()
            }
            refreshTick++
        }
    }

    if (pendingDelete.isNotEmpty()) {
        DeleteDialog(
            tab = selectedTab,
            files = pendingDelete,
            // Con archivos marcados siempre se pregunta
            canStopAsking = !selecting,
            onDismiss = { pendingDelete = emptyList() },
            onConfirm = { stopAsking ->
                if (stopAsking) StorageManager.setAsksBeforeDelete(context, false)
                deleteFiles(pendingDelete)
                pendingDelete = emptyList()
                markedPaths = emptySet()
            },
        )
    }

    if (renameTarget != null) {
        RenameDialog(
            file = renameTarget!!,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                val target = renameTarget
                renameTarget = null
                if (target != null) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            RenameUtil.renameAndRetag(context, target, newName)
                        }
                        refreshTick++
                    }
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_library),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.metallic(ColorPart.TITLES),
            color = TaoluColors.of(ColorPart.TITLES),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilterChip(
                selected = selectedTab == LibraryTab.AUDIO,
                onClick = {
                    selectedTab = LibraryTab.AUDIO
                    markedPaths = emptySet()
                    listState.requestScrollToItem(0)
                },
                label = { Text(stringResource(R.string.taolu_audio), style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            )
            FilterChip(
                selected = selectedTab == LibraryTab.VIDEO,
                onClick = {
                    selectedTab = LibraryTab.VIDEO
                    markedPaths = emptySet()
                    listState.requestScrollToItem(0)
                },
                label = { Text(stringResource(R.string.taolu_video), style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { newValue ->
                    searchQuery = newValue
                    listState.requestScrollToItem(0)
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.taolu_search_by_name)) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.nav_search),
                        modifier = Modifier.metallic(ColorPart.ICONS),
                        tint = TaoluColors.of(ColorPart.ICONS),
                    )
                },
            )
            Box {
                IconButton(onClick = { sortMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Sort,
                        contentDescription = stringResource(R.string.taolu_sort),
                        modifier = Modifier.metallic(ColorPart.ICONS),
                        tint = TaoluColors.of(ColorPart.ICONS),
                    )
                }
                TaoluMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    LibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            onClick = {
                                sortMode = option
                                sortMenuExpanded = false
                                listState.requestScrollToItem(0)
                            },
                        )
                    }
                }
            }
        }

        if (files.isNotEmpty()) {
            SummaryRow(
                text = if (selecting) {
                    stringResource(R.string.taolu_marked_of, markedFiles.size, files.size) +
                        " · ${totalSize(markedFiles)}"
                } else {
                    "${context.countText(selectedTab.countRes, files.size)} · ${totalSize(files)}"
                },
                selecting = selecting,
                onMarkAll = { markedPaths = files.map { it.path }.toSet() },
                onDelete = { pendingDelete = markedFiles },
                onClose = { markedPaths = emptySet() },
            )
        }

        when {
            allFiles == null -> {
                // Cargando
            }
            files.isEmpty() -> {
                TaoluCard {
                    Text(
                        text = if (searchQuery.isBlank()) {
                            stringResource(
                                R.string.taolu_no_files,
                                stringResource(selectedTab.labelRes),
                            )
                        } else {
                            stringResource(R.string.taolu_no_results, searchQuery)
                        },
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = files,
                        key = { it.path },
                        contentType = { "file" },
                    ) { item ->
                        FileItemRow(
                            item = item,
                            showQuality = selectedTab == LibraryTab.VIDEO,
                            selecting = selecting,
                            marked = item.path in markedPaths,
                            onToggleMark = { toggleMark(item) },
                            onOpen = { openFile(context, File(item.path)) },
                            onShare = { shareFile(context, File(item.path)) },
                            // Solo la música va a Drive; en Video el botón comparte directo
                            onUploadToDrive = if (selectedTab == LibraryTab.AUDIO) {
                                { uploadToDrive(context, File(item.path)) }
                            } else {
                                null
                            },
                            onRename = { renameTarget = File(item.path) },
                            onDelete = {
                                if (StorageManager.asksBeforeDelete(context)) {
                                    pendingDelete = listOf(item)
                                } else {
                                    deleteFiles(listOf(item))
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private enum class LibraryTab(val labelRes: Int, val countRes: Int) {
    AUDIO(R.string.taolu_audio, R.plurals.taolu_songs),
    VIDEO(R.string.taolu_video, R.plurals.taolu_videos),
}

private enum class LibrarySort(val labelRes: Int) {
    NAME_AZ(R.string.taolu_sort_name_az),
    NAME_ZA(R.string.taolu_sort_name_za),
    NEWEST(R.string.taolu_sort_newest),
    OLDEST(R.string.taolu_sort_oldest),
    SIZE_DESC(R.string.taolu_sort_largest),
    SIZE_ASC(R.string.taolu_sort_smallest),
}

private fun totalSize(files: List<FileItem>): String =
    DownloadProgressTracker.formatBytes(files.sumOf { it.sizeBytes })

/** Cantidad y espacio usado; con archivos marcados, también las acciones sobre ellos. */
@Composable
private fun SummaryRow(
    text: String,
    selecting: Boolean,
    onMarkAll: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        // Alto fijo: así la lista no salta al empezar a marcar
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selecting) {
            IconButton(onClick = onMarkAll) {
                Icon(
                    imageVector = Icons.Rounded.SelectAll,
                    contentDescription = stringResource(R.string.taolu_mark_all),
                    modifier = Modifier.metallic(ColorPart.ICONS),
                    tint = TaoluColors.of(ColorPart.ICONS),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.taolu_delete_marked),
                    modifier = Modifier.metallic(ColorPart.DELETE),
                    tint = TaoluColors.of(ColorPart.DELETE),
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.taolu_clear_marks),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileItemRow(
    item: FileItem,
    showQuality: Boolean,
    selecting: Boolean,
    marked: Boolean,
    onToggleMark: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onUploadToDrive: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var shareMenuExpanded by remember { mutableStateOf(false) }
    val quality by produceState(
        initialValue = qualityCache[qualityKey(item)].orEmpty(),
        item,
        showQuality,
    ) {
        value = if (showQuality) withContext(Dispatchers.IO) { videoQuality(item) } else ""
    }

    TaoluCard(
        modifier = Modifier.combinedClickable(
            onLongClick = onToggleMark,
            onClick = if (selecting) onToggleMark else onOpen,
        ),
        shape = MaterialTheme.shapes.medium,
        color = if (marked) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    modifier = Modifier.metallic(ColorPart.FILE_NAMES),
                    style = MaterialTheme.typography.bodyLarge,
                    color = fileNameColor(default = MaterialTheme.colorScheme.onSurface),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(quality, DownloadProgressTracker.formatBytes(item.sizeBytes))
                        .filter { it.isNotEmpty() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selecting) {
                Checkbox(checked = marked, onCheckedChange = { onToggleMark() })
            } else {
                IconButton(onClick = onRename) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.taolu_rename),
                        modifier = Modifier.metallic(ColorPart.EDIT),
                        tint = TaoluColors.of(ColorPart.EDIT),
                    )
                }
                Box {
                    IconButton(
                        onClick = {
                            if (onUploadToDrive != null) shareMenuExpanded = true else onShare()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.taolu_share),
                            modifier = Modifier.metallic(ColorPart.ICONS),
                            tint = TaoluColors.of(ColorPart.ICONS),
                        )
                    }
                    TaoluMenu(
                        expanded = shareMenuExpanded,
                        onDismissRequest = { shareMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.taolu_upload_to_drive)) },
                            onClick = {
                                shareMenuExpanded = false
                                onUploadToDrive?.invoke()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.taolu_share)) },
                            onClick = {
                                shareMenuExpanded = false
                                onShare()
                            },
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.taolu_delete),
                        modifier = Modifier.metallic(ColorPart.DELETE),
                        tint = TaoluColors.of(ColorPart.DELETE),
                    )
                }
            }
        }
    }
}

private fun qualityKey(item: FileItem): String = "${item.path}|${item.lastModified}"

/** "1080p" según el tamaño real de la imagen, o vacío si el archivo no se puede leer. */
private fun videoQuality(item: FileItem): String =
    qualityCache.getOrPut(qualityKey(item)) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(item.path)
            val width = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            if (width == null || height == null) "" else qualityLabel(width, height)
        } catch (e: RuntimeException) {
            ""
        } finally {
            runCatching { retriever.release() }
        }
    }

/** Como lo llama YouTube: un video panorámico de 1920x800 también es "1080p". */
private fun qualityLabel(width: Int, height: Int): String {
    val lines = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
    val standard = STANDARD_QUALITIES.firstOrNull { abs(it - lines) <= it / 20 }
    return "${standard ?: lines}p"
}

@Composable
private fun DeleteDialog(
    tab: LibraryTab,
    files: List<FileItem>,
    canStopAsking: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (stopAsking: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var stopAsking by remember { mutableStateOf(false) }
    val single = files.singleOrNull()

    TaoluDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    single == null -> stringResource(
                        R.string.taolu_delete_many_title,
                        context.countText(tab.countRes, files.size),
                    )
                    tab == LibraryTab.AUDIO -> stringResource(R.string.taolu_delete_song_title)
                    else -> stringResource(R.string.taolu_delete_video_title)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (single != null) {
                    Text(text = single.name, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text(stringResource(R.string.taolu_delete_detail, totalSize(files)))
                if (canStopAsking) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { stopAsking = !stopAsking },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = stopAsking, onCheckedChange = { stopAsking = it })
                        Text(stringResource(R.string.taolu_dont_ask_again))
                    }
                    if (stopAsking) {
                        Text(
                            text = stringResource(R.string.taolu_ask_again_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TaoluButton(
                onClick = { onConfirm(stopAsking) },
                shape = MaterialTheme.shapes.medium,
                part = ColorPart.DELETE,
            ) {
                Text(stringResource(R.string.taolu_delete))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.taolu_cancel))
            }
        },
    )
}

@Composable
private fun RenameDialog(
    file: File,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val baseName = file.nameWithoutExtension
    var text by remember { mutableStateOf(baseName) }

    TaoluDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.taolu_rename)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.taolu_new_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TaoluButton(
                onClick = { onConfirm(text) },
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.taolu_save))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.taolu_cancel))
            }
        },
    )
}

private fun openFile(context: android.content.Context, file: File) {
    val uri = fileToUri(context, file)
    val mime = when (file.extension.lowercase()) {
        "mp4" -> "video/mp4"
        "opus" -> "audio/ogg"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        else -> "*/*"
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun shareFile(context: android.content.Context, file: File) {
    context.startActivity(
        Intent.createChooser(buildSendIntent(context, file), context.text(R.string.taolu_share)),
    )
}

/** Abre la pantalla de subida de la app de Drive, donde se elige la carpeta. */
private fun uploadToDrive(context: android.content.Context, file: File) {
    val intent = buildSendIntent(context, file).setPackage(DRIVE_PACKAGE)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, context.text(R.string.taolu_drive_missing), Toast.LENGTH_SHORT).show()
    }
}

private fun buildSendIntent(context: android.content.Context, file: File): Intent {
    val mime = when (file.extension.lowercase()) {
        "mp4" -> "video/mp4"
        "opus" -> "audio/ogg"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        else -> "*/*"
    }
    return Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, fileToUri(context, file))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private fun fileToUri(context: android.content.Context, file: File): Uri {
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.provider",
        file,
    )
}

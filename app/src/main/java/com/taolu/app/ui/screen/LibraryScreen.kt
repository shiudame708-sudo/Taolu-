/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.taolu.app.util.RenameUtil
import com.taolu.app.util.StorageManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DRIVE_PACKAGE = "com.google.android.apps.docs"

private data class FileItem(
    val path: String,
    val name: String,
    val sizeMb: Long,
    val lastModified: Long,
)

@Composable
fun LibraryScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(LibraryTab.AUDIO) }
    var refreshTick by remember { mutableStateOf(0) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(LibrarySort.NAME_AZ) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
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
                    sizeMb = f.length() / (1024 * 1024),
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
            LibrarySort.SIZE_DESC -> filtered.sortedByDescending { it.sizeMb }
            LibrarySort.SIZE_ASC -> filtered.sortedBy { it.sizeMb }
        }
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
            text = "Biblioteca",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilterChip(
                selected = selectedTab == LibraryTab.AUDIO,
                onClick = {
                    selectedTab = LibraryTab.AUDIO
                    listState.requestScrollToItem(0)
                },
                label = { Text("Audio", style = MaterialTheme.typography.labelLarge) },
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
                    listState.requestScrollToItem(0)
                },
                label = { Text("Video", style = MaterialTheme.typography.labelLarge) },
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
                placeholder = { Text("Buscar por nombre") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Buscar",
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
            )
            Box {
                IconButton(onClick = { sortMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Sort,
                        contentDescription = "Ordenar",
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    LibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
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

        when {
            allFiles == null -> {
                // Cargando
            }
            files.isEmpty() -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = if (searchQuery.isBlank())
                            "No hay archivos en ${if (selectedTab == LibraryTab.AUDIO) "Audio" else "Video"}"
                        else "Sin resultados para \"$searchQuery\"",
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
                                File(item.path).delete()
                                refreshTick++
                            },
                        )
                    }
                }
            }
        }
    }
}

private enum class LibraryTab { AUDIO, VIDEO }

private enum class LibrarySort(val label: String) {
    NAME_AZ("Nombre A-Z"),
    NAME_ZA("Nombre Z-A"),
    NEWEST("Más reciente"),
    OLDEST("Más antiguo"),
    SIZE_DESC("Tamaño mayor"),
    SIZE_ASC("Tamaño menor"),
}

@Composable
private fun FileItemRow(
    item: FileItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onUploadToDrive: (() -> Unit)?,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var shareMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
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
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.sizeMb} MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRename) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Renombrar",
                    tint = MaterialTheme.colorScheme.primary,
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
                        contentDescription = "Compartir",
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
                DropdownMenu(
                    expanded = shareMenuExpanded,
                    onDismissRequest = { shareMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Subir a Drive") },
                        onClick = {
                            shareMenuExpanded = false
                            onUploadToDrive?.invoke()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Compartir") },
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
                    contentDescription = "Borrar",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun RenameDialog(
    file: File,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val baseName = file.nameWithoutExtension
    var text by remember { mutableStateOf(baseName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renombrar") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Nuevo nombre") },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("Cancelar")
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
    context.startActivity(Intent.createChooser(buildSendIntent(context, file), "Compartir"))
}

/** Abre la pantalla de subida de la app de Drive, donde se elige la carpeta. */
private fun uploadToDrive(context: android.content.Context, file: File) {
    val intent = buildSendIntent(context, file).setPackage(DRIVE_PACKAGE)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No encontré la app de Google Drive", Toast.LENGTH_SHORT).show()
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

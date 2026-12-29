package com.taolu.app.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.download.SequentialDownloadViewModel
import com.junkfood.seal.download.VideoQuality
import com.taolu.app.ui.component.QualityOptions
import com.taolu.app.ui.component.VideoPreview
import com.taolu.app.util.SearchHistory
import com.taolu.app.util.SearchSuggestions
import com.taolu.app.util.VideoDetails
import com.taolu.app.util.YoutubeResult
import com.taolu.app.util.YoutubeSearch
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SUGGESTION_DELAY_MS = 250L
private const val MAX_HISTORY_WHILE_TYPING = 3
// Pide más videos cuando faltan estos para llegar al final
private const val LOAD_MORE_BEFORE_END = 5
private const val SEARCH_CACHE_TTL_MS = 20 * 60 * 1000L // 20 minutos

private data class SearchCacheEntry(
    val results: ArrayList<YoutubeResult>,
    val nextPage: String?,
    val timestampMs: Long,
)

// Caché en memoria, por proceso. No sobrevive a reinicios de la app (es intencional).
private val searchCache = mutableMapOf<String, SearchCacheEntry>()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: SequentialDownloadViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var query by rememberSaveable { mutableStateOf("") }
    var results by rememberSaveable { mutableStateOf<ArrayList<YoutubeResult>?>(null) }
    var nextPage by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var moreJob by remember { mutableStateOf<Job?>(null) }
    var moreFailed by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<YoutubeResult?>(null) }
    var lastQuery by rememberSaveable { mutableStateOf("") }
    var history by remember { mutableStateOf(SearchHistory.load(context)) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var isTyping by remember { mutableStateOf(false) }

    LaunchedEffect(query, isTyping) {
        val text = query.trim()
        if (!isTyping || text.isEmpty()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        // Espera una pausa al escribir, para no consultar por cada letra
        delay(SUGGESTION_DELAY_MS)
        suggestions = SearchSuggestions.fetch(text)
    }

    BackHandler(enabled = isTyping) { focusManager.clearFocus() }

    fun search() {
        val text = query.trim()
        if (text.isEmpty()) return
        focusManager.clearFocus()
        history = SearchHistory.add(context, text)
        searchJob?.cancel()
        moreJob?.cancel()
        moreFailed = false
        errorMessage = null

        val cached = searchCache[text.lowercase()]
        val now = System.currentTimeMillis()
        if (cached != null && (now - cached.timestampMs) < SEARCH_CACHE_TTL_MS) {
            listState.requestScrollToItem(0)
            results = cached.results
            nextPage = cached.nextPage
            lastQuery = text
            return
        }

        isLoading = true
        searchJob = scope.launch {
            try {
                val found = YoutubeSearch.search(text)
                listState.requestScrollToItem(0)
                results = found.results
                nextPage = found.nextPage
                lastQuery = text
                searchCache[text.lowercase()] =
                    SearchCacheEntry(found.results, found.nextPage, System.currentTimeMillis())
                isLoading = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: ""
                errorMessage = if (isRateLimitMessage(msg)) {
                    "YouTube bloqueó temporalmente la búsqueda (429). Espera unos minutos."
                } else {
                    e.toUserMessage()
                }
                isLoading = false
            }
        }
    }

    fun loadMore() {
        val page = nextPage ?: return
        if (moreJob?.isActive == true) return
        moreFailed = false
        moreJob = scope.launch {
            val current = results.orEmpty()
            val more = YoutubeSearch.more(page)
            if (more == null) {
                moreFailed = true
                return@launch
            }
            // YouTube a veces repite videos entre una tanda y otra
            val all = ArrayList((current + more.results).distinctBy { it.id })
            results = all
            // Si no trajo nada nuevo se da por terminado, para no pedir sin fin
            nextPage = more.nextPage.takeIf { all.size > current.size }
            searchCache.computeIfPresent(lastQuery.lowercase()) { _, entry ->
                entry.copy(results = all, nextPage = nextPage)
            }
        }
    }

    fun download(
        item: YoutubeResult,
        mode: SequentialDownloadEngine.Mode,
        quality: VideoQuality? = null,
    ) {
        viewModel.enqueue(
            context,
            item.url,
            mode,
            title = item.title,
            quality = quality,
            // Sin una calidad elegida, baja la más alta que tenga
            maxQuality = quality == null,
        )
        selected = null
        Toast.makeText(context, "Agregado a la cola", Toast.LENGTH_SHORT).show()
    }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().onFocusChanged { isTyping = it.isFocused },
            placeholder = { Text("Buscar en YouTube") },
            trailingIcon = {
                Row {
                    if (isTyping && query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Borrar texto")
                        }
                    }
                    IconButton(onClick = { search() }, enabled = query.isNotBlank() && !isLoading) {
                        Icon(Icons.Rounded.Search, contentDescription = "Buscar")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (!isLoading) search() }),
        )
        Spacer(Modifier.height(12.dp))

        val currentResults = results
        val currentError = errorMessage
        val typed = query.trim()
        val shownHistory = if (typed.isEmpty()) {
            history
        } else {
            history.filter { it.contains(typed, ignoreCase = true) }.take(MAX_HISTORY_WHILE_TYPING)
        }
        val shownSuggestions = suggestions.filterNot { suggestion ->
            shownHistory.any { it.equals(suggestion, ignoreCase = true) }
        }
        when {
            isTyping && (shownHistory.isNotEmpty() || shownSuggestions.isNotEmpty()) ->
                SuggestionList(
                    history = shownHistory,
                    suggestions = shownSuggestions,
                    onPick = {
                        query = it
                        search()
                    },
                    onRemove = { history = SearchHistory.remove(context, it) },
                    onClearHistory =
                        if (typed.isEmpty()) {
                            { history = SearchHistory.clear(context) }
                        } else {
                            null
                        },
                )
            // Mientras llegan las sugerencias no se muestran los resultados de otra búsqueda
            isTyping && typed.isNotEmpty() && !typed.equals(lastQuery, ignoreCase = true) -> Unit
            isLoading -> LoadingMessage()
            currentError != null ->
                CenteredMessage(currentError, color = MaterialTheme.colorScheme.error)
            currentResults == null -> CenteredMessage("Busca un video o una canción")
            currentResults.isEmpty() -> CenteredMessage("Sin resultados para \"$lastQuery\"")
            else ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(items = currentResults, key = { _, item -> item.id }) { index, item ->
                        if (index >= currentResults.size - LOAD_MORE_BEFORE_END) {
                            LaunchedEffect(nextPage) { if (!moreFailed) loadMore() }
                        }
                        ResultRow(item = item, onClick = { selected = item })
                    }
                    if (nextPage != null) {
                        item(key = "cargar_mas") {
                            LoadMoreRow(failed = moreFailed, onRetry = { loadMore() })
                        }
                    }
                }
        }
    }

    selected?.let { item ->
        var choosingQuality by remember(item.id) { mutableStateOf(false) }
        val details by produceState<VideoDetails?>(initialValue = null, item.id) {
            value = YoutubeSearch.details(item.id)
        }
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            VideoPreview(
                videoId = item.id,
                thumbnail = item.thumbnail,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            )
            if (choosingQuality) {
                QualityOptions(
                    title = item.title,
                    url = item.url,
                    onPick = { download(item, SequentialDownloadEngine.Mode.VIDEO, it) },
                    onMax = { download(item, SequentialDownloadEngine.Mode.VIDEO) },
                )
            } else {
                DownloadOptions(
                    item = item,
                    details = details,
                    onMaxQuality = { download(item, SequentialDownloadEngine.Mode.VIDEO) },
                    onSeeQualities = { choosingQuality = true },
                    onAudio = { download(item, SequentialDownloadEngine.Mode.AUDIO_OPUS) },
                )
            }
        }
    }
}

/** Búsquedas anteriores y, debajo, lo que sugiere YouTube. */
@Composable
private fun SuggestionList(
    history: List<String>,
    suggestions: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearHistory: (() -> Unit)?,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // Deja subir los últimos por encima del teclado
        contentPadding = WindowInsets.ime.asPaddingValues(),
    ) {
        items(items = history, key = { "historial:$it" }) { text ->
            SuggestionRow(
                icon = Icons.Rounded.History,
                text = text,
                onClick = { onPick(text) },
                onRemove = { onRemove(text) },
            )
        }
        items(items = suggestions, key = { "sugerencia:$it" }) { text ->
            SuggestionRow(icon = Icons.Rounded.Search, text = text, onClick = { onPick(text) })
        }
        if (onClearHistory != null) {
            item(key = "borrar_historial") {
                TextButton(onClick = onClearHistory, modifier = Modifier.fillMaxWidth()) {
                    Text("Borrar historial")
                }
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClick = onClick)
                .height(48.dp)
                .padding(start = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Quitar del historial",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResultRow(item: YoutubeResult, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.clickable(onClick = onClick).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = item.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier.width(128.dp)
                        .aspectRatio(16f / 9f)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.uploader != null) {
                    Text(
                        text = item.uploader,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.durationSeconds != null) {
                    Text(
                        text = formatDuration(item.durationSeconds),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadOptions(
    item: YoutubeResult,
    details: VideoDetails?,
    onMaxQuality: () -> Unit,
    onSeeQualities: () -> Unit,
    onAudio: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VideoInfo(item, details)
        Button(
            onClick = onMaxQuality,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
        ) {
            Text("Video en máxima calidad")
        }
        OutlinedButton(
            onClick = onSeeQualities,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
        ) {
            Text("Ver calidades")
        }
        Button(
            onClick = onAudio,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
        ) {
            Text("Descargar audio (Opus)")
        }
    }
}

/** Nombre, canal y "03:52 · 28 nov 2014 · 1.234 vistas". */
@Composable
private fun VideoInfo(item: YoutubeResult, details: VideoDetails?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.uploader != null) {
            Text(
                text = item.uploader,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = listOfNotNull(
                item.durationSeconds?.let { formatDuration(it) },
                details?.date,
                details?.views,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoadMoreRow(failed: Boolean, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
        if (failed) {
            TextButton(onClick = onRetry) { Text("No cargaron más videos. Reintentar") }
        } else {
            CircularProgressIndicator()
        }
    }
}

@Composable
private fun LoadingMessage() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text("Buscando...", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CenteredMessage(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun Exception.toUserMessage(): String {
    val detail = message?.lines()?.lastOrNull { it.isNotBlank() }?.trim()
    return if (detail == null) "No se pudo buscar" else "No se pudo buscar.\n$detail"
}

private fun isRateLimitMessage(message: String): Boolean {
    val lower = message.lowercase()
    return lower.contains("http error 429") ||
        lower.contains("429: too many requests") ||
        lower.contains("rate-limited") ||
        lower.contains("rate limited")
}

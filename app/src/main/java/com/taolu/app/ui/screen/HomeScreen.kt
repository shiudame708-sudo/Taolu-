package com.taolu.app.ui.screen

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.junkfood.seal.download.VideoQualityFetcher
import com.junkfood.seal.util.DownloadProgressTracker
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.Serializable
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject

private const val MAX_RESULTS = 15
private const val SEARCH_CACHE_TTL_MS = 20 * 60 * 1000L // 20 minutos

private data class YoutubeResult(
    val id: String,
    val title: String,
    val thumbnail: String,
    val uploader: String?,
    val durationSeconds: Long?,
) : Serializable {
    val url: String
        get() = "https://www.youtube.com/watch?v=$id"
}

private data class SearchCacheEntry(
    val results: ArrayList<YoutubeResult>,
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
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var selected by remember { mutableStateOf<YoutubeResult?>(null) }
    var lastQuery by remember { mutableStateOf("") }

    fun search() {
        val text = query.trim()
        if (text.isEmpty()) return
        focusManager.clearFocus()
        searchJob?.cancel()
        errorMessage = null

        val cached = searchCache[text.lowercase()]
        val now = System.currentTimeMillis()
        if (cached != null && (now - cached.timestampMs) < SEARCH_CACHE_TTL_MS) {
            results = cached.results
            lastQuery = text
            return
        }

        isLoading = true
        searchJob = scope.launch {
            try {
                val found = searchYoutube(text)
                listState.requestScrollToItem(0)
                results = found
                lastQuery = text
                searchCache[text.lowercase()] = SearchCacheEntry(found, System.currentTimeMillis())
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
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Buscar en YouTube") },
            trailingIcon = {
                IconButton(onClick = { search() }, enabled = query.isNotBlank() && !isLoading) {
                    Icon(Icons.Rounded.Search, contentDescription = "Buscar")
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
        when {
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
                    items(items = currentResults, key = { it.id }) { item ->
                        ResultRow(item = item, onClick = { selected = item })
                    }
                }
        }
    }

    selected?.let { item ->
        var choosingQuality by remember(item.id) { mutableStateOf(false) }
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            if (choosingQuality) {
                QualityOptions(
                    title = item.title,
                    url = item.url,
                    onPick = { download(item, SequentialDownloadEngine.Mode.VIDEO, it) },
                    onMax = { download(item, SequentialDownloadEngine.Mode.VIDEO) },
                )
            } else {
                DownloadOptions(
                    title = item.title,
                    onMaxQuality = { download(item, SequentialDownloadEngine.Mode.VIDEO) },
                    onSeeQualities = { choosingQuality = true },
                    onAudio = { download(item, SequentialDownloadEngine.Mode.AUDIO_OPUS) },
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
    title: String,
    onMaxQuality: () -> Unit,
    onSeeQualities: () -> Unit,
    onAudio: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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

/** Calidades reales del video. La consulta se cancela sola si se cierra la ventana. */
@Composable
private fun QualityOptions(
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
            error = e.toQualityMessage()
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
                    Text("Reintentar")
                }
                TextButton(onClick = onMax) { Text("Agregar en máxima calidad") }
            }
            else -> {
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator()
                Text(
                    text = "Buscando calidades… $seconds s",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onMax) { Text("No esperar: bajar en máxima calidad") }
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
            Text(text = quality.label + fps, style = MaterialTheme.typography.titleSmall)
            Text(
                text = quality.sizeBytes?.let { DownloadProgressTracker.formatBytes(it) }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

private suspend fun searchYoutube(query: String): ArrayList<YoutubeResult> =
    runInterruptible(Dispatchers.IO) {
        val request =
            YoutubeDLRequest("ytsearch$MAX_RESULTS:$query")
                .addOption("--flat-playlist")
                .addOption("--dump-single-json")
                .addOption("--no-warnings")
        val res = YoutubeDL.getInstance().execute(request, "search_${System.nanoTime()}") { _, _, _ -> }
        if (res.exitCode != 0) throw IllegalStateException(res.out)
        parseResults(res.out)
    }

private fun parseResults(output: String): ArrayList<YoutubeResult> {
    val results = ArrayList<YoutubeResult>()
    val seenIds = HashSet<String>()
    val entries = JSONObject(output).optJSONArray("entries") ?: return results
    for (i in 0 until entries.length()) {
        val entry = entries.optJSONObject(i) ?: continue
        val id = entry.stringOrNull("id") ?: continue
        if (!seenIds.add(id)) continue
        results.add(
            YoutubeResult(
                id = id,
                title = entry.stringOrNull("title") ?: "Sin título",
                thumbnail = entry.thumbnailUrl(id),
                uploader = entry.stringOrNull("uploader") ?: entry.stringOrNull("channel"),
                durationSeconds = entry.optDouble("duration").takeIf { it > 0 }?.toLong(),
            )
        )
    }
    return results
}

private fun JSONObject.thumbnailUrl(id: String): String {
    stringOrNull("thumbnail")?.let { return it }
    val list = optJSONArray("thumbnails")
    if (list != null && list.length() > 0) {
        list.optJSONObject(list.length() - 1)?.stringOrNull("url")?.let { return it }
    }
    return "https://i.ytimg.com/vi/$id/hqdefault.jpg"
}

private fun JSONObject.stringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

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

private fun Exception.toQualityMessage(): String {
    val text = message.orEmpty()
    return when {
        SequentialDownloadEngine.isBotCheck(text) || SequentialDownloadEngine.isRateLimited(text) ->
            "YouTube está frenando las consultas. Espera un rato, o agrégalo a la cola y Taolu reintenta sola."
        SequentialDownloadEngine.isNetworkError(text) -> "Sin conexión. Revisa tu red."
        else -> {
            val detail = text.lines().lastOrNull { it.isNotBlank() }?.trim()
            if (detail == null) "No se pudieron ver las calidades" else "No se pudieron ver las calidades.\n$detail"
        }
    }
}

private fun isRateLimitMessage(message: String): Boolean {
    val lower = message.lowercase()
    return lower.contains("http error 429") ||
        lower.contains("429: too many requests") ||
        lower.contains("rate-limited") ||
        lower.contains("rate limited")
}

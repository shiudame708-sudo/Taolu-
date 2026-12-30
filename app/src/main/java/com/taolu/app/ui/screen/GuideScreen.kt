/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.taolu.app.ui.component.GuideDrawing
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.component.TaoluCard
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.metallic

/** Un tema de las instrucciones. */
internal enum class GuideTopic(
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    @StringRes vararg val steps: Int,
) {
    DOWNLOAD(
        R.string.taolu_guide_download, Icons.Rounded.Download,
        R.string.taolu_guide_download_1, R.string.taolu_guide_download_2,
        R.string.taolu_guide_download_3, R.string.taolu_guide_download_4,
        R.string.taolu_guide_download_5,
    ),
    SHARE(
        R.string.taolu_guide_share, Icons.Rounded.Share,
        R.string.taolu_guide_share_1, R.string.taolu_guide_share_2,
        R.string.taolu_guide_share_3, R.string.taolu_guide_share_4,
    ),
    PLAYER(
        R.string.taolu_guide_player, Icons.Rounded.PlayArrow,
        R.string.taolu_guide_player_1, R.string.taolu_guide_player_2,
        R.string.taolu_guide_player_3, R.string.taolu_guide_player_4,
    ),
    QUEUE(
        R.string.taolu_guide_queue, Icons.Rounded.SwapVert,
        R.string.taolu_guide_queue_1, R.string.taolu_guide_queue_2,
        R.string.taolu_guide_queue_3, R.string.taolu_guide_queue_4,
    ),
    LIBRARY(
        R.string.nav_library, Icons.Rounded.VideoLibrary,
        R.string.taolu_guide_library_1, R.string.taolu_guide_library_2,
        R.string.taolu_guide_library_3, R.string.taolu_guide_library_4,
    ),
    SAVING(
        R.string.taolu_guide_saving, Icons.Rounded.Folder,
        R.string.taolu_guide_saving_1, R.string.taolu_guide_saving_2,
        R.string.taolu_guide_saving_3, R.string.taolu_guide_saving_4,
    ),
    COLORS(
        R.string.taolu_guide_colors, Icons.Rounded.Palette,
        R.string.taolu_guide_colors_1, R.string.taolu_guide_colors_2,
        R.string.taolu_guide_colors_3, R.string.taolu_guide_colors_4,
    ),
    COOKIES(
        R.string.taolu_guide_cookies, Icons.Rounded.Cookie,
        R.string.taolu_guide_cookies_1, R.string.taolu_guide_cookies_2,
        R.string.taolu_guide_cookies_3, R.string.taolu_guide_cookies_4,
    ),
    BLOCKED(
        R.string.taolu_guide_blocked, Icons.Rounded.Block,
        R.string.taolu_guide_blocked_1, R.string.taolu_guide_blocked_2,
        R.string.taolu_guide_blocked_3,
    ),
}

/** Instrucciones de uso: la lista de temas o, al tocar uno, su explicación. */
@Composable
fun GuideScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    var topic by rememberSaveable { mutableStateOf<GuideTopic?>(null) }

    BackHandler(enabled = topic != null) { topic = null }

    val current = topic
    // Cada tema empieza arriba, aunque el anterior se haya bajado
    key(current) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (current == null) onDone() else topic = null }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.taolu_back),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    text = stringResource(current?.titleRes ?: R.string.taolu_guide),
                    modifier = Modifier.metallic(ColorPart.TITLES),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TaoluColors.of(ColorPart.TITLES),
                )
            }
            if (current == null) {
                GuideTopic.entries.forEach { option ->
                    TopicCard(topic = option, onClick = { topic = option })
                }
            } else {
                TopicContent(topic = current, onNext = { topic = it })
            }
        }
    }
}

@Composable
private fun TopicCard(topic: GuideTopic, onClick: () -> Unit) {
    TaoluCard(onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                topic.icon,
                contentDescription = null,
                modifier = Modifier.metallic(ColorPart.ICONS),
                tint = TaoluColors.of(ColorPart.ICONS),
            )
            Text(
                text = stringResource(topic.titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun TopicContent(topic: GuideTopic, onNext: (GuideTopic) -> Unit) {
    GuideDrawing(topic)
    TaoluCard {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            topic.steps.forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "${index + 1}",
                        modifier = Modifier.metallic(ColorPart.DETAILS),
                        style = MaterialTheme.typography.titleMedium,
                        color = TaoluColors.of(ColorPart.DETAILS),
                    )
                    Text(
                        text = stringResource(step),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
    GuideTopic.entries.getOrNull(topic.ordinal + 1)?.let { next ->
        TaoluButton(
            onClick = { onNext(next) },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
        ) {
            Icon(next.icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(next.titleRes),
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

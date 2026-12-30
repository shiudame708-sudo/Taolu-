/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.taolu.app.ui.screen.GuideTopic
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.metallic
import com.taolu.app.ui.theme.paintedBackground

/** Un pedacito de la app que ilustra [topic], con los colores que tenga puestos cada quien. */
@Composable
internal fun GuideDrawing(topic: GuideTopic) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(MaterialTheme.shapes.large)
            .background(TaoluColors.of(ColorPart.BACKGROUND))
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (topic) {
            GuideTopic.DOWNLOAD -> DownloadDrawing()
            GuideTopic.SHARE -> ShareDrawing()
            GuideTopic.PLAYER -> PlayerDrawing()
            GuideTopic.QUEUE -> QueueDrawing()
            GuideTopic.LIBRARY -> LibraryDrawing()
            GuideTopic.SAVING -> SavingDrawing()
            GuideTopic.COLORS -> ColorsDrawing()
            GuideTopic.COOKIES -> PartIcon(Icons.Rounded.Cookie, ColorPart.ICONS, 72.dp)
            GuideTopic.BLOCKED -> BlockedDrawing()
        }
    }
}

@Composable
private fun PartIcon(icon: ImageVector, part: ColorPart, size: Dp) {
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier.size(size).metallic(part),
        tint = TaoluColors.of(part),
    )
}

@Composable
private fun PartPill(label: String, part: ColorPart, textPart: ColorPart, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .paintedBackground(part, CircleShape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            modifier = Modifier.metallic(textPart),
            style = MaterialTheme.typography.labelLarge,
            color = TaoluColors.of(textPart),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DownloadDrawing() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, TaoluColors.of(ColorPart.BUTTONS), CircleShape)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.taolu_search_youtube),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PartIcon(Icons.Rounded.Search, ColorPart.ICONS, 20.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PartPill(
                label = stringResource(R.string.taolu_video),
                part = ColorPart.VIDEO_BUTTON,
                textPart = ColorPart.VIDEO_TEXT,
                modifier = Modifier.weight(1f),
            )
            PartPill(
                label = stringResource(R.string.taolu_audio),
                part = ColorPart.AUDIO_BUTTON,
                textPart = ColorPart.AUDIO_TEXT,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ShareDrawing() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PartIcon(Icons.Rounded.Share, ColorPart.ICONS, 44.dp)
        Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Taolu",
            modifier = Modifier.metallic(ColorPart.APP_NAME),
            style = MaterialTheme.typography.headlineMedium,
            color = TaoluColors.of(ColorPart.APP_NAME),
        )
    }
}

@Composable
private fun PlayerDrawing() {
    Box(
        modifier = Modifier
            .width(208.dp)
            .height(117.dp)
            .clip(MaterialTheme.shapes.small)
            .background(TaoluColors.of(ColorPart.CARDS)),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.paintedBackground(ColorPart.BUTTONS, CircleShape).padding(8.dp)) {
            PartIcon(Icons.Rounded.PlayArrow, ColorPart.BUTTONS_TEXT, 32.dp)
        }
        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
            PartIcon(Icons.Rounded.Fullscreen, ColorPart.ICONS, 24.dp)
        }
    }
}

@Composable
private fun QueueDrawing() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .paintedBackground(ColorPart.QUEUE_BOX, MaterialTheme.shapes.small)
                .padding(10.dp),
        ) {
            PartIcon(Icons.Rounded.SwapVert, ColorPart.QUEUE_ARROWS, 28.dp)
        }
        TaoluCard(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.small) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.taolu_status_downloading) + " 60%",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(progress = { 0.6f }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun LibraryDrawing() {
    TaoluCard(shape = MaterialTheme.shapes.medium) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.taolu_video),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = TaoluColors.of(ColorPart.FILE_NAMES),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PartIcon(Icons.Rounded.Edit, ColorPart.EDIT, 24.dp)
            PartIcon(Icons.Rounded.Share, ColorPart.ICONS, 24.dp)
            PartIcon(Icons.Rounded.Delete, ColorPart.DELETE, 24.dp)
        }
    }
}

@Composable
private fun SavingDrawing() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        listOf("Taolu/Audio", "Taolu/Video").forEach { folder ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PartIcon(Icons.Rounded.Folder, ColorPart.ICONS, 36.dp)
                Text(
                    text = folder,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun ColorsDrawing() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            ColorPart.APP_NAME,
            ColorPart.VIDEO_BUTTON,
            ColorPart.AUDIO_BUTTON,
            ColorPart.CARDS,
            ColorPart.DELETE,
        ).forEach { part ->
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .paintedBackground(part, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
        }
    }
}

@Composable
private fun BlockedDrawing() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PartIcon(Icons.Rounded.HourglassTop, ColorPart.ICONS, 48.dp)
        Text(
            text = stringResource(R.string.taolu_status_waiting_retry),
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

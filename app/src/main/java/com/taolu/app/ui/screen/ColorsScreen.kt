/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.taolu.app.ui.component.ColorPickerSheet
import com.taolu.app.ui.component.TaoluCard
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.ColorTheme
import com.taolu.app.ui.theme.ColorThemes
import com.taolu.app.ui.theme.Finish
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.labelOnMetal
import com.taolu.app.ui.theme.metallic
import com.taolu.app.ui.theme.paintedBackground
import com.taolu.app.ui.theme.textOn

/** Temas listos y, debajo, cada parte de la app con su color. */
@Composable
internal fun ColorsScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<ColorPart?>(null) }

    BackHandler(onBack = onDone)

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.taolu_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(R.string.taolu_colors),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Queda fija arriba: se ve también con la rueda abierta
        ColorsPreview()

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.taolu_themes),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ColorThemes.forEach { theme ->
                    ThemeOption(
                        theme = theme,
                        selected = TaoluColors.isUsing(theme),
                        onClick = { TaoluColors.use(context, theme) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.taolu_each_part),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            TaoluCard {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    ColorPart.entries.forEach { part ->
                        PartRow(part = part, onClick = { editing = part })
                    }
                }
            }
        }
    }

    editing?.let { part ->
        ColorPickerSheet(
            part = part,
            onDismiss = {
                TaoluColors.save(context)
                editing = null
            },
        )
    }
}

@Composable
private fun PartRow(part: ColorPart, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.size(32.dp)
                    .paintedBackground(part, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
        Text(
            text = stringResource(part.labelRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun Dot(color: Color, size: Int) {
    Box(
        modifier =
            Modifier.size(size.dp)
                .clip(CircleShape)
                .background(color)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
}

@Composable
private fun ThemeOption(theme: ColorTheme, selected: Boolean, onClick: () -> Unit) {
    fun colorOf(part: ColorPart): Color = theme.colors[part] ?: part.default ?: Color.White

    Column(
        modifier = Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier =
                Modifier.clip(MaterialTheme.shapes.small)
                    .background(colorOf(ColorPart.BACKGROUND))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.onBackground
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        shape = MaterialTheme.shapes.small,
                    )
                    .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Dot(colorOf(ColorPart.BUTTONS), size = 18)
            Dot(colorOf(ColorPart.ICONS), size = 18)
        }
        Text(
            text = stringResource(theme.labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** La app en miniatura, con todas las partes que se pueden pintar. */
@Composable
private fun ColorsPreview() {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(TaoluColors.of(ColorPart.BACKGROUND))
                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Taolu",
                modifier = Modifier.metallic(ColorPart.APP_NAME),
                style = MaterialTheme.typography.titleMedium,
                color = TaoluColors.of(ColorPart.APP_NAME),
            )
            Text(
                text = stringResource(R.string.nav_library),
                modifier = Modifier.metallic(ColorPart.TITLES),
                style = MaterialTheme.typography.titleMedium,
                color = TaoluColors.of(ColorPart.TITLES),
            )
            Spacer(Modifier.weight(1f))
            PreviewWindow()
        }
        TaoluCard(modifier = Modifier.padding(horizontal = 14.dp), shape = MaterialTheme.shapes.small) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.taolu_video),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "03:52",
                        modifier = Modifier.metallic(ColorPart.DETAILS),
                        style = MaterialTheme.typography.bodySmall,
                        color = TaoluColors.of(ColorPart.DETAILS),
                    )
                }
                PreviewIcon(Icons.Rounded.Edit, ColorPart.EDIT)
                PreviewIcon(Icons.Rounded.Share, ColorPart.ICONS)
                PreviewIcon(Icons.Rounded.Delete, ColorPart.DELETE)
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PreviewButton(
                label = stringResource(R.string.taolu_video),
                part = ColorPart.BUTTONS,
                flatLabelColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.weight(1f),
            )
            PreviewButton(
                label = stringResource(R.string.taolu_audio),
                part = ColorPart.AUDIO_BUTTON,
                flatLabelColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .background(TaoluColors.of(ColorPart.BAR))
                    .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PreviewIcon(Icons.Rounded.Home, ColorPart.TABS)
            PreviewIcon(Icons.Rounded.Search, ColorPart.TABS)
            Box(
                modifier =
                    Modifier.paintedBackground(ColorPart.TAB_PILL, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                PreviewIcon(Icons.Rounded.VideoLibrary, ColorPart.TAB_ACTIVE)
            }
            PreviewIcon(Icons.Rounded.Settings, ColorPart.TABS)
        }
    }
}

@Composable
private fun PreviewWindow() {
    val color = TaoluColors.of(ColorPart.WINDOWS)
    Text(
        text = "···",
        modifier =
            Modifier.clip(MaterialTheme.shapes.extraSmall)
                .background(color)
                .padding(horizontal = 12.dp, vertical = 2.dp),
        style = MaterialTheme.typography.titleSmall,
        color = textOn(color),
    )
}

@Composable
private fun PreviewIcon(icon: ImageVector, part: ColorPart) {
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier.size(20.dp).metallic(part),
        tint = TaoluColors.of(part),
    )
}

@Composable
private fun PreviewButton(
    label: String,
    part: ColorPart,
    flatLabelColor: Color,
    modifier: Modifier,
) {
    Box(
        modifier = modifier.paintedBackground(part, CircleShape).padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (TaoluColors.finishOf(part) == Finish.FLAT) flatLabelColor else labelOnMetal(part),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

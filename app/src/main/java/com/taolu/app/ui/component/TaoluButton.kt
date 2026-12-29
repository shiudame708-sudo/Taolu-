/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.Finish
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.labelOnMetal
import com.taolu.app.ui.theme.paintedBackground

/** Botón con el color de [part] y, si se eligió, su acabado metálico. */
@Composable
internal fun TaoluButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    part: ColorPart = ColorPart.BUTTONS,
    content: @Composable RowScope.() -> Unit,
) {
    if (TaoluColors.finishOf(part) == Finish.FLAT) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(
                containerColor = TaoluColors.of(part),
                contentColor = when (part) {
                    ColorPart.AUDIO_BUTTON -> MaterialTheme.colorScheme.onSecondary
                    ColorPart.DELETE -> MaterialTheme.colorScheme.onError
                    else -> MaterialTheme.colorScheme.onPrimary
                },
            ),
            content = content,
        )
        return
    }
    // El botón de Material solo admite un color de fondo, no un degradado
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .alpha(if (enabled) 1f else 0.4f)
            .paintedBackground(part, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(
                minWidth = ButtonDefaults.MinWidth,
                minHeight = ButtonDefaults.MinHeight,
            )
            .padding(ButtonDefaults.ContentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides labelOnMetal(part)) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
        }
    }
}

/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.taolu.app.ui.theme.ReadableOn

/** Tarjeta de todo el ancho, con letras que se leen sobre su color. */
@Composable
internal fun TaoluCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    color: Color = MaterialTheme.colorScheme.surfaceVariant,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val clickable = if (onClick == null) Modifier else Modifier.clip(shape).clickable(onClick = onClick)
    ReadableOn(color) {
        Surface(
            modifier = modifier.fillMaxWidth().then(clickable),
            shape = shape,
            color = color,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            content = content,
        )
    }
}

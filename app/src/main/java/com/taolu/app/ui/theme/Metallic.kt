/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R

/** Cómo refleja la luz una parte. El metal es un degradado sacado de su color. */
enum class Finish(@StringRes val labelRes: Int) {
    FLAT(R.string.taolu_finish_flat),
    SATIN(R.string.taolu_finish_satin),
    CHROME(R.string.taolu_finish_chrome),
}

private fun Color.lighter(amount: Float): Color = lerp(this, Color.White, amount)

private fun Color.darker(amount: Float): Color = lerp(this, Color.Black, amount)

private fun reflections(color: Color, finish: Finish): List<Pair<Float, Color>> = when (finish) {
    Finish.FLAT -> listOf(0f to color, 1f to color)
    Finish.SATIN -> listOf(
        0f to color.darker(0.15f),
        0.45f to color.lighter(0.4f),
        1f to color.darker(0.15f),
    )
    Finish.CHROME -> listOf(
        0f to color.lighter(0.4f),
        0.28f to color.darker(0.2f),
        0.46f to color.lighter(0.85f),
        0.57f to color,
        0.78f to color.darker(0.3f),
        1f to color.lighter(0.45f),
    )
}

private fun metalBrush(part: ColorPart, size: Size): Brush = Brush.linearGradient(
    *reflections(TaoluColors.of(part), TaoluColors.finishOf(part)).toTypedArray(),
    start = Offset.Zero,
    end = Offset(size.width, size.height),
)

/** Tiñe un texto o un icono con el acabado de [part]. En plano no hace nada. */
fun Modifier.metallic(part: ColorPart): Modifier {
    if (TaoluColors.finishOf(part) == Finish.FLAT) return this
    // En una capa aparte, para que el degradado caiga solo sobre lo dibujado
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(brush = metalBrush(part, size), blendMode = BlendMode.SrcAtop)
        }
}

/** Fondo con el color y el acabado de [part]. */
fun Modifier.paintedBackground(part: ColorPart, shape: Shape): Modifier =
    clip(shape).drawBehind { drawRect(brush = metalBrush(part, size)) }

/** Letras para poner sobre [part]: las que mejor se lean en su zona más difícil. */
fun labelOnMetal(part: ColorPart): Color {
    val tones = reflections(TaoluColors.of(part), TaoluColors.finishOf(part)).map { it.second }
    val black = Color(0xFF141414)
    val white = tones.minOf { contrast(Color.White, it) }
    return if (white >= tones.minOf { contrast(black, it) }) Color.White else black
}

private val PillSize = DpSize(56.dp, 32.dp)

/** El óvalo de la pestaña activa, detrás del icono y más grande que él. */
fun Modifier.metallicPill(): Modifier {
    if (TaoluColors.finishOf(ColorPart.TAB_PILL) == Finish.FLAT) return this
    return drawBehind {
        val pill = PillSize.toSize()
        translate(left = (size.width - pill.width) / 2f, top = (size.height - pill.height) / 2f) {
            drawRoundRect(
                brush = metalBrush(ColorPart.TAB_PILL, pill),
                size = pill,
                cornerRadius = CornerRadius(pill.height / 2f),
            )
        }
    }
}

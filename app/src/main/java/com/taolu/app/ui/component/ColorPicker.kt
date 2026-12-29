/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.theme.ColorFamilies
import com.taolu.app.ui.theme.ColorPart
import com.taolu.app.ui.theme.DarkFamily
import com.taolu.app.ui.theme.Finish
import com.taolu.app.ui.theme.TaoluColors
import com.taolu.app.ui.theme.textOn
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private const val TONES_PER_ROW = 3

private val WheelSize = 184.dp

private val Backgrounds =
    setOf(ColorPart.BACKGROUND, ColorPart.CARDS, ColorPart.BAR, ColorPart.WINDOWS)

/** Un color como lo ve la rueda: el ángulo es [hue], la distancia al centro [saturation]. */
private data class WheelColor(val hue: Float, val saturation: Float, val brightness: Float) {
    fun toColor(): Color = Color.hsv(hue, saturation, brightness)
}

private fun Color.toWheelColor(): WheelColor {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    return WheelColor(hsv[0].coerceIn(0f, 360f), hsv[1].coerceIn(0f, 1f), hsv[2].coerceIn(0f, 1f))
}

/** Tipos de color, sus tonos y, al lado, la rueda. La app se pinta mientras se elige. */
@Composable
internal fun ColorPickerSheet(part: ColorPart, onDismiss: () -> Unit) {
    var picked by remember(part) { mutableStateOf(TaoluColors.of(part).toWheelColor()) }
    var family by remember(part) {
        // Para un fondo oscuro se empieza por los oscuros
        mutableStateOf(if (picked.brightness < 0.35f) DarkFamily else ColorFamilies.first())
    }
    var wheelBrightness by remember(part) { mutableFloatStateOf(family.brightness) }

    fun pick(color: WheelColor) {
        picked = color
        TaoluColors.preview(part, color.toColor())
    }

    // Sin oscurecer lo de atrás: así se ve el color real
    TaoluSheet(onDismiss = onDismiss, scrimColor = Color.Transparent) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(part.labelRes),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(
                    onClick = {
                        TaoluColors.preview(part, null)
                        TaoluColors.previewFinish(part, Finish.FLAT)
                        picked = TaoluColors.of(part).toWheelColor()
                    },
                ) {
                    Text(stringResource(R.string.taolu_folder_reset), color = MaterialTheme.colorScheme.onSurface)
                }
                TaoluButton(onClick = onDismiss) { Text(stringResource(R.string.taolu_done)) }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ColorFamilies.forEach { option ->
                    FilterChip(
                        selected = option == family,
                        onClick = {
                            family = option
                            wheelBrightness = option.brightness
                        },
                        label = { Text(stringResource(option.labelRes)) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToneGrid(
                    tones = family.tones,
                    selected = picked.toColor(),
                    onPick = { pick(it.toWheelColor()) },
                )
                ColorWheel(
                    color = picked,
                    maxSaturation = family.maxSaturation,
                    brightness = wheelBrightness,
                    onPick = { pick(it) },
                    modifier = Modifier.weight(1f).height(WheelSize),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.taolu_brightness),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = picked.brightness,
                    onValueChange = {
                        wheelBrightness = it
                        pick(picked.copy(brightness = it))
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            // En los fondos no: los reflejos detrás de las letras no dejarían leer
            if (part !in Backgrounds) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.taolu_finish),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Finish.entries.forEach { finish ->
                            FilterChip(
                                selected = TaoluColors.finishOf(part) == finish,
                                onClick = { TaoluColors.previewFinish(part, finish) },
                                label = { Text(stringResource(finish.labelRes)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToneGrid(tones: List<Color>, selected: Color, onPick: (Color) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tones.chunked(TONES_PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tone ->
                    val isSelected = tone.toArgb() == selected.toArgb()
                    Box(
                        modifier =
                            Modifier.size(30.dp)
                                .clip(CircleShape)
                                .background(tone)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color =
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                    shape = CircleShape,
                                )
                                .clickable { onPick(tone) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorWheel(
    color: WheelColor,
    maxSaturation: Float,
    brightness: Float,
    onPick: (WheelColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnPick by rememberUpdatedState(onPick)
    val currentMax by rememberUpdatedState(maxSaturation)
    val currentBrightness by rememberUpdatedState(brightness)

    Canvas(
        modifier =
            modifier.pointerInput(Unit) {
                fun colorAt(position: Offset): WheelColor {
                    val dx = position.x - size.width / 2f
                    val dy = position.y - size.height / 2f
                    val degrees = atan2(dy, dx) * 180f / PI.toFloat()
                    val distance = hypot(dx, dy) / (min(size.width, size.height) / 2f)
                    return WheelColor(
                        hue = (degrees + 360f) % 360f,
                        saturation = distance.coerceIn(0f, 1f) * currentMax,
                        brightness = currentBrightness,
                    )
                }
                awaitEachGesture {
                    // Se consume para que la ventana no se arrastre con el dedo
                    val down = awaitFirstDown()
                    down.consume()
                    currentOnPick(colorAt(down.position))
                    drag(down.id) { change ->
                        change.consume()
                        currentOnPick(colorAt(change.position))
                    }
                }
            },
    ) {
        val radius = size.minDimension / 2f
        // Con el brillo al mínimo la rueda quedaría toda negra
        val shown = brightness.coerceAtLeast(0.2f)
        val hues = (0..12).map { Color.hsv((it * 30f) % 360f, maxSaturation, shown) }
        val middle = Color.hsv(0f, 0f, shown)
        drawCircle(brush = Brush.sweepGradient(hues), radius = radius)
        drawCircle(
            brush = Brush.radialGradient(listOf(middle, middle.copy(alpha = 0f)), radius = radius),
            radius = radius,
        )

        val angle = color.hue / 180f * PI.toFloat()
        val distance = (color.saturation / maxSaturation).coerceAtMost(1f) * radius
        val marker = center + Offset(cos(angle) * distance, sin(angle) * distance)
        val picked = color.toColor()
        drawCircle(color = picked, radius = 11.dp.toPx(), center = marker)
        drawCircle(
            color = textOn(picked),
            radius = 11.dp.toPx(),
            center = marker,
            style = Stroke(width = 3.dp.toPx()),
        )
    }
}

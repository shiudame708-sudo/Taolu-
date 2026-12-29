/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.theme

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.junkfood.seal.R

/**
 * Cada parte de la app que se puede pintar. Con [default] null, mientras no se elija uno, el
 * color sale de otras partes: ver [TaoluColors.of].
 */
enum class ColorPart(@StringRes val labelRes: Int, val default: Color?) {
    BACKGROUND(R.string.taolu_part_background, DarkBackground),
    CARDS(R.string.taolu_part_cards, DarkSurfaceVariant),
    BAR(R.string.taolu_part_bar, DarkSurface),
    WINDOWS(R.string.taolu_part_windows, Color(0xFF1D1B20)),
    APP_NAME(R.string.taolu_part_app_name, NeonRedPrimaryDark),
    TITLES(R.string.taolu_part_titles, null),
    FILE_NAMES(R.string.taolu_part_file_names, null),
    TAB_ACTIVE(R.string.taolu_part_tab_active, NeonBlueSecondaryDark),
    TAB_PILL(R.string.taolu_part_tab_pill, Color(0xFF4A0A0A)),
    TABS(R.string.taolu_part_tabs, null),
    VIDEO_BUTTON(R.string.taolu_part_video_button, null),
    VIDEO_TEXT(R.string.taolu_part_video_text, null),
    AUDIO_BUTTON(R.string.taolu_part_audio_button, NeonBlueSecondaryDark),
    AUDIO_TEXT(R.string.taolu_part_audio_text, null),
    BUTTONS(R.string.taolu_part_buttons, NeonRedPrimaryDark),
    BUTTONS_TEXT(R.string.taolu_part_buttons_text, null),
    ICONS(R.string.taolu_part_icons, NeonBlueSecondaryDark),
    QUEUE_BOX(R.string.taolu_part_queue_box, null),
    QUEUE_ARROWS(R.string.taolu_part_queue_arrows, null),
    EDIT(R.string.taolu_part_edit, NeonRedPrimaryDark),
    DELETE(R.string.taolu_part_delete, NeonRedAccentDark),
    DETAILS(R.string.taolu_part_details, NeonBlueSecondaryDark),
}

/** Los colores elegidos. Al cambiar uno, la app se repinta sola. */
object TaoluColors {
    private const val PREFS_NAME = "taolu_colors"

    private var isLoaded = false

    /** Solo las partes cambiadas; las demás usan su color de fábrica. */
    var custom by mutableStateOf<Map<ColorPart, Color>>(emptyMap())
        private set

    /** Solo las partes a las que se les eligió acabado. */
    var finishes by mutableStateOf<Map<ColorPart, Finish>>(emptyMap())
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (isLoaded) return
        isLoaded = true
        val saved = prefs(context)
        custom = ColorPart.entries
            .filter { saved.contains(it.name) }
            .associateWith { Color(saved.getInt(it.name, 0)) }
        finishes = ColorPart.entries.mapNotNull { part ->
            Finish.entries.getOrNull(saved.getInt(finishKey(part), -1))?.let { part to it }
        }.toMap()
    }

    /** Pinta sin guardar, para ver el cambio mientras se mueve el dedo. Null vuelve al de fábrica. */
    fun preview(part: ColorPart, color: Color?) {
        custom = if (color == null) custom - part else custom + (part to color)
    }

    fun previewFinish(part: ColorPart, finish: Finish?) {
        finishes = if (finish == null) finishes - part else finishes + (part to finish)
    }

    private fun finishKey(part: ColorPart) = "${part.name}_finish"

    fun save(context: Context) {
        prefs(context).edit().apply {
            clear()
            custom.forEach { (part, color) -> putInt(part.name, color.toArgb()) }
            finishes.forEach { (part, finish) -> putInt(finishKey(part), finish.ordinal) }
        }.apply()
    }

    fun use(context: Context, theme: ColorTheme) {
        custom = theme.colors
        finishes = theme.finishes
        save(context)
    }

    fun isUsing(theme: ColorTheme): Boolean = 
        custom == theme.colors && finishes.filterValues { it != Finish.FLAT } == theme.finishes

    fun finishOf(part: ColorPart): Finish = finishes[part] ?: when (part) {
        ColorPart.QUEUE_ARROWS -> finishOf(ColorPart.ICONS)
        ColorPart.VIDEO_BUTTON -> finishOf(ColorPart.BUTTONS)
        ColorPart.VIDEO_TEXT -> finishOf(ColorPart.BUTTONS_TEXT)
        else -> Finish.FLAT
    }

    fun of(part: ColorPart): Color = custom[part] ?: part.default ?: when (part) {
        ColorPart.TABS -> mutedTextOn(of(ColorPart.BAR))
        ColorPart.FILE_NAMES -> textOn(of(ColorPart.CARDS))
        // Mientras no se le elija color, el botón de video va con los demás
        ColorPart.VIDEO_BUTTON -> of(ColorPart.BUTTONS)
        ColorPart.VIDEO_TEXT ->
            if (ColorPart.VIDEO_BUTTON in custom || ColorPart.VIDEO_BUTTON in finishes) {
                labelFor(ColorPart.VIDEO_BUTTON, factory = Color.White)
            } else {
                of(ColorPart.BUTTONS_TEXT)
            }
        ColorPart.BUTTONS_TEXT -> labelFor(ColorPart.BUTTONS, factory = Color.White)
        ColorPart.AUDIO_TEXT -> labelFor(ColorPart.AUDIO_BUTTON, factory = Color(0xFF001F24))
        ColorPart.QUEUE_BOX -> softAudio()
        ColorPart.QUEUE_ARROWS -> of(ColorPart.ICONS)
        else -> textOn(of(ColorPart.BACKGROUND))
    }

    private fun labelFor(button: ColorPart, factory: Color): Color = when {
        finishOf(button) != Finish.FLAT -> labelOnMetal(button)
        button in custom -> labelOn(of(button))
        else -> factory
    }

    private fun softAudio(): Color =
        if (ColorPart.AUDIO_BUTTON in custom) {
            lerp(of(ColorPart.AUDIO_BUTTON), of(ColorPart.BACKGROUND), 0.65f)
        } else {
            DefaultAudioSoft
        }

    /** El color elegido para las letras de un botón, si también se lee en su versión apagada. */
    private fun chosenLabel(chosen: Color?, soft: Color): Color? =
        chosen?.takeIf { contrast(it, soft) >= 3f }

    internal fun scheme(): ColorScheme {
        val background = of(ColorPart.BACKGROUND)
        val bar = of(ColorPart.BAR)
        val windows = of(ColorPart.WINDOWS)
        val buttons = of(ColorPart.BUTTONS)
        val audio = of(ColorPart.AUDIO_BUTTON)
        val delete = of(ColorPart.DELETE)
        val ownVideo = ColorPart.VIDEO_BUTTON in custom || ColorPart.BUTTONS in custom
        val ownAudio = ColorPart.AUDIO_BUTTON in custom
        val ownWindows = ColorPart.WINDOWS in custom
        val videoSoft =
            if (ownVideo) lerp(of(ColorPart.VIDEO_BUTTON), background, 0.65f) else Color(0xFF4A0A0A)
        val videoText = custom[ColorPart.VIDEO_TEXT] ?: custom[ColorPart.BUTTONS_TEXT]
        val audioSoft = softAudio()
        val base = darkColorScheme(
            primary = buttons,
            onPrimary = of(ColorPart.BUTTONS_TEXT),
            primaryContainer = videoSoft,
            onPrimaryContainer = chosenLabel(videoText, videoSoft)
                ?: if (ownVideo) textOn(videoSoft) else Color(0xFFFFB3B8),
            secondary = audio,
            onSecondary = of(ColorPart.AUDIO_TEXT),
            secondaryContainer = audioSoft,
            onSecondaryContainer = chosenLabel(custom[ColorPart.AUDIO_TEXT], audioSoft)
                ?: if (ownAudio) textOn(audioSoft) else Color(0xFFB3EFFF),
            tertiary = NeonBlueAccentDark,
            background = background,
            surface = bar,
            surfaceVariant = of(ColorPart.CARDS),
            surfaceContainerLow = windows,
            surfaceContainerHigh = if (ownWindows) windows else DarkSurfaceElevated,
            error = NeonRedAccentDark,
        ).readableOn(background)
        return base.copy(
            surfaceContainer = if (ownWindows) windows else base.surfaceContainer,
            onError = if (ColorPart.DELETE in custom) labelOn(delete) else base.onError,
        )
    }
}

private val DefaultAudioSoft = Color(0xFF003544)

// Sobre los fondos de fábrica se conservan los tonos rojizos originales
private val DefaultSurfaces = setOf(
    DarkBackground,
    DarkSurface,
    DarkSurfaceVariant,
    DarkSurfaceElevated,
    DefaultAudioSoft,
    ColorPart.WINDOWS.default,
)

internal fun contrast(a: Color, b: Color): Float {
    val light = maxOf(a.luminance(), b.luminance())
    val dark = minOf(a.luminance(), b.luminance())
    return (light + 0.05f) / (dark + 0.05f)
}

/** Claro u oscuro, el que mejor se lea sobre [background]. */
fun textOn(background: Color): Color {
    if (background in DefaultSurfaces) return DarkOnSurface
    val black = Color(0xFF141414)
    return if (contrast(Color.White, background) >= contrast(black, background)) Color.White else black
}

/** Para botones: letras gruesas, que en blanco se leen bien sobre casi cualquier color vivo. */
private fun labelOn(button: Color): Color =
    if (contrast(Color.White, button) >= 3f) Color.White else textOn(button)

/** Como [textOn], más suave, mientras se siga leyendo bien. */
fun mutedTextOn(background: Color): Color {
    if (background in DefaultSurfaces) return DarkOnSurfaceVariant
    val text = textOn(background)
    val muted = lerp(text, background, 0.25f)
    return if (contrast(muted, background) >= 4.5f) muted else text
}

private fun ColorScheme.readableOn(background: Color): ColorScheme = copy(
    onBackground = textOn(background),
    onSurface = textOn(background),
    onSurfaceVariant = mutedTextOn(background),
    outline = if (background in DefaultSurfaces) DarkOutline else lerp(background, textOn(background), 0.3f),
)

/** Las letras de [content] se adaptan a [background], que puede ser muy distinto al de la app. */
@Composable
fun ReadableOn(background: Color, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.readableOn(background),
        content = content,
    )
}

/** Para envolver fichas, ventanas y menús. */
@Composable
fun WindowTheme(content: @Composable () -> Unit) {
    ReadableOn(MaterialTheme.colorScheme.surfaceContainerHigh, content)
}

/** Iconos que de fábrica son discretos, pero que siguen el color de los iconos si se elige uno. */
@Composable
fun quietIconColor(): Color =
    TaoluColors.custom[ColorPart.ICONS] ?: MaterialTheme.colorScheme.onSurfaceVariant

/** El color elegido para los nombres de videos y canciones, o [default] si no se eligió. */
@Composable
fun fileNameColor(default: Color = Color.Unspecified): Color =
    TaoluColors.custom[ColorPart.FILE_NAMES] ?: default

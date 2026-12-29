/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.junkfood.seal.R

/** Un tema listo. Vacío es el de fábrica. */
class ColorTheme(
    @StringRes val labelRes: Int,
    val colors: Map<ColorPart, Color>,
    val finishes: Map<ColorPart, Finish> = emptyMap(),
)

private fun theme(
    background: Long,
    bar: Long,
    cards: Long,
    windows: Long,
    main: Long,
    second: Long,
): Map<ColorPart, Color> = mapOf(
    ColorPart.BACKGROUND to Color(background),
    ColorPart.CARDS to Color(cards),
    ColorPart.BAR to Color(bar),
    ColorPart.WINDOWS to Color(windows),
    ColorPart.APP_NAME to Color(main),
    ColorPart.TAB_ACTIVE to Color(second),
    ColorPart.TAB_PILL to lerp(Color(main), Color(background), 0.65f),
    ColorPart.BUTTONS to Color(main),
    ColorPart.AUDIO_BUTTON to Color(second),
    ColorPart.ICONS to Color(second),
    ColorPart.EDIT to Color(main),
    ColorPart.DETAILS to Color(second),
)

val ColorThemes = listOf(
    ColorTheme(R.string.taolu_theme_red, emptyMap()),
    ColorTheme(
        R.string.taolu_theme_blue,
        theme(0xFF050B1A, 0xFF08122A, 0xFF0C1935, 0xFF101F40, 0xFF2D7DFF, 0xFF40E0FF),
    ),
    ColorTheme(
        R.string.taolu_theme_green,
        theme(0xFF04140A, 0xFF071E10, 0xFF0A2816, 0xFF0E321C, 0xFF00C853, 0xFFB2FF59),
    ),
    ColorTheme(
        R.string.taolu_theme_purple,
        theme(0xFF10051A, 0xFF180826, 0xFF200C32, 0xFF29103F, 0xFFA040FF, 0xFFFF6FE0),
    ),
    ColorTheme(
        R.string.taolu_theme_black,
        theme(0xFF000000, 0xFF0A0A0A, 0xFF161616, 0xFF1C1C1C, 0xFFFF2D2D, 0xFF00E5FF),
    ),
    ColorTheme(
        R.string.taolu_theme_gold,
        theme(0xFF100D06, 0xFF181409, 0xFF221C0E, 0xFF2A2312, 0xFFD4AF37, 0xFFC0C0C0),
        mapOf(
            ColorPart.APP_NAME to Finish.SATIN,
            ColorPart.BUTTONS to Finish.CHROME,
            ColorPart.AUDIO_BUTTON to Finish.CHROME,
            ColorPart.TAB_PILL to Finish.SATIN,
        ),
    ),
    ColorTheme(
        R.string.taolu_theme_rainbow,
        mapOf(
            ColorPart.BACKGROUND to Color(0xFF0B0B1E),
            ColorPart.CARDS to Color(0xFF1B1B3A),
            ColorPart.BAR to Color(0xFF1A1038),
            ColorPart.WINDOWS to Color(0xFF241B45),
            ColorPart.APP_NAME to Color(0xFFFF3D3D),
            ColorPart.TITLES to Color(0xFFFF9100),
            ColorPart.TAB_ACTIVE to Color(0xFFFFEA00),
            ColorPart.TAB_PILL to Color(0xFF5B1FA8),
            ColorPart.TABS to Color(0xFF7DF9B5),
            ColorPart.BUTTONS to Color(0xFFD500F9),
            ColorPart.AUDIO_BUTTON to Color(0xFF00E676),
            ColorPart.ICONS to Color(0xFF18FFFF),
            ColorPart.EDIT to Color(0xFFFFEA00),
            ColorPart.DELETE to Color(0xFFFF5252),
            ColorPart.DETAILS to Color(0xFF40C4FF),
        ),
    ),
)

/**
 * Un tipo de color: sus tonos principales y cómo arranca la rueda, de modo que en "Pastel" la
 * rueda da pasteles y en "Neón" da neones.
 */
class ColorFamily(
    @StringRes val labelRes: Int,
    val maxSaturation: Float,
    val brightness: Float,
    vararg tones: Long,
) {
    val tones: List<Color> = tones.map { Color(it) }
}

/** Para fondos. */
val DarkFamily = ColorFamily(
    R.string.taolu_family_dark, 1f, 0.22f,
    0xFF1A0505, 0xFF2B0A0A, 0xFF26120A,
    0xFF1F1A05, 0xFF0A1F0D, 0xFF04140A,
    0xFF06201E, 0xFF051B24, 0xFF050B1A,
    0xFF0C1445, 0xFF10051A, 0xFF240A35,
    0xFF260818, 0xFF121212, 0xFF000000,
)

val ColorFamilies = listOf(
    ColorFamily(
        R.string.taolu_family_normal, 1f, 0.9f,
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835,
        0xFF43A047, 0xFF00897B, 0xFF00ACC1,
        0xFF1E88E5, 0xFF3949AB, 0xFF8E24AA,
        0xFFD81B60, 0xFF795548, 0xFF757575,
        0xFFFFFFFF, 0xFFBDBDBD, 0xFF000000,
    ),
    ColorFamily(
        R.string.taolu_family_neon, 1f, 1f,
        0xFFFF1744, 0xFFFF2D2D, 0xFFFF6D00,
        0xFFFFAB00, 0xFFFFFF00, 0xFFC6FF00,
        0xFF39FF14, 0xFF00FF85, 0xFF00FFD5,
        0xFF00E5FF, 0xFF2979FF, 0xFF651FFF,
        0xFFBF00FF, 0xFFFF00E5, 0xFFFF1493,
    ),
    ColorFamily(
        R.string.taolu_family_pastel, 0.4f, 1f,
        0xFFFFADAD, 0xFFFFC8A2, 0xFFFFD6A5,
        0xFFFDFFB6, 0xFFE2F0CB, 0xFFCAFFBF,
        0xFFB5EAD7, 0xFFA8E6E6, 0xFF9BF6FF,
        0xFFA0C4FF, 0xFFBDB2FF, 0xFFD7BDE2,
        0xFFFFC6FF, 0xFFFFC2D1, 0xFFF5E6D3,
    ),
    ColorFamily(
        R.string.taolu_family_metallic, 0.55f, 0.75f,
        0xFFD4AF37, 0xFFB5A642, 0xFFCD7F32,
        0xFFB87333, 0xFFB76E79, 0xFFF1DDB8,
        0xFFE5E4E2, 0xFFC0C0C0, 0xFF8D918D,
        0xFF71797E, 0xFF48494B, 0xFF4F7CAC,
        0xFF3E8E7E, 0xFF7D5BA6, 0xFFA63D40,
    ),
    DarkFamily,
    ColorFamily(
        R.string.taolu_family_earth, 0.7f, 0.6f,
        0xFF8B4513, 0xFFA0522D, 0xFFC1693C,
        0xFFCC7722, 0xFFD2A679, 0xFFE3C9A8,
        0xFF6B4423, 0xFF4E342E, 0xFF7B3F00,
        0xFF6B8E23, 0xFF556B2F, 0xFF8A9A5B,
        0xFF9C6B4F, 0xFF7D7461, 0xFF9E3B2C,
    ),
)

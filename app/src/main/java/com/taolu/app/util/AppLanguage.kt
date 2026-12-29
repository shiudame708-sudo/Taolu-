/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.setLanguage
import java.util.Locale

/** Un idioma de la app, con su nombre escrito en ese mismo idioma. */
class AppLanguage(tag: String, val name: String) {
    val locale: Locale = Locale.forLanguageTag(tag)
}

object AppLanguages {
    /** Los que tienen su archivo strings_taolu.xml. Las etiquetas son las de LocaleLanguageCodeMap. */
    val all = listOf(
        AppLanguage("es", "Español"),
        AppLanguage("en-US", "English"),
        AppLanguage("pt", "Português"),
        AppLanguage("fr", "Français"),
        AppLanguage("it", "Italiano"),
        AppLanguage("de", "Deutsch"),
        AppLanguage("ja", "日本語"),
        AppLanguage("ko", "한국어"),
        AppLanguage("zh-Hans", "简体中文"),
        AppLanguage("hi", "हिन्दी"),
    )

    /** El idioma elegido, o null si se usa el del celular. */
    fun chosen(): Locale? = AppCompatDelegate.getApplicationLocales()[0]

    fun nameOf(locale: Locale): String =
        all.find { it.locale.language == locale.language }?.name ?: locale.getDisplayName(locale)

    /** Cambia el idioma y recarga la pantalla. Con null vuelve al del celular. */
    fun choose(locale: Locale?) {
        PreferenceUtil.saveLocalePreference(locale)
        setLanguage(locale)
    }
}

/**
 * Este contexto en el idioma elegido. Desde Android 13 lo hace el sistema; antes, solo se
 * traduce sola la pantalla principal, y no las notificaciones ni la ficha al compartir.
 */
fun Context.inAppLanguage(): Context {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return this
    val locale = PreferenceUtil.getLocaleFromPreference() ?: return this
    val onlyLanguage = Configuration().apply {
        fontScale = 0f
        setLocale(locale)
    }
    return createConfigurationContext(onlyLanguage)
}

/** Un texto de la app, para usar fuera de las pantallas. */
fun Context.text(@StringRes id: Int, vararg args: Any): String =
    inAppLanguage().getString(id, *args)

fun Context.countText(@PluralsRes id: Int, count: Int): String =
    inAppLanguage().resources.getQuantityString(id, count, count)

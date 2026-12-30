/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import android.content.Context

/** Por dónde va la bienvenida, que sale una sola vez. */
enum class WelcomeStep { LANGUAGE, GUIDE_QUESTION, DONE }

object Welcome {
    private const val PREFS_NAME = "taolu_welcome"
    private const val KEY_STEP = "step"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun step(context: Context): WelcomeStep =
        WelcomeStep.entries.getOrElse(prefs(context).getInt(KEY_STEP, 0)) { WelcomeStep.DONE }

    fun save(context: Context, step: WelcomeStep) {
        prefs(context).edit().putInt(KEY_STEP, step.ordinal).apply()
    }
}

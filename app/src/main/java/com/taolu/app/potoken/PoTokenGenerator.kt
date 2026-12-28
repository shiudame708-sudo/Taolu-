/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 * Adapted from NewPipe (GPL-3.0).
 */
package com.taolu.app.potoken

import android.content.Context
import io.reactivex.rxjava3.core.Single
import java.io.Closeable

interface PoTokenGenerator : Closeable {
    fun generatePoToken(identifier: String): Single<String>

    fun isExpired(): Boolean

    interface Factory {
        fun newPoTokenGenerator(context: Context): Single<PoTokenGenerator>
    }
}

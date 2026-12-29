/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File

object StorageManager {
    private const val PREFS_NAME = "taolu_storage_prefs"
    private const val KEY_CUSTOM_AUDIO = "custom_audio_dir"
    private const val KEY_CUSTOM_VIDEO = "custom_video_dir"
    private const val KEY_ASK_BEFORE_DELETE = "ask_before_delete"

    val defaultRootDir: File
        get() = File(Environment.getExternalStorageDirectory(), "Taolu")

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getRootDir(context: Context): File = defaultRootDir

    fun getDefaultAudioDir(context: Context): File = File(defaultRootDir, "Audio")

    fun getDefaultVideoDir(context: Context): File = File(defaultRootDir, "Video")

    fun getAudioDir(context: Context): File {
        val custom = getPrefs(context).getString(KEY_CUSTOM_AUDIO, null)
        return if (!custom.isNullOrBlank()) File(custom) else getDefaultAudioDir(context)
    }

    fun getVideoDir(context: Context): File {
        val custom = getPrefs(context).getString(KEY_CUSTOM_VIDEO, null)
        return if (!custom.isNullOrBlank()) File(custom) else getDefaultVideoDir(context)
    }

    fun setCustomAudioDir(context: Context, path: String?) {
        getPrefs(context).edit().apply {
            if (path.isNullOrBlank()) remove(KEY_CUSTOM_AUDIO) else putString(KEY_CUSTOM_AUDIO, path)
        }.apply()
        ensureDirectories(context)
    }

    fun setCustomVideoDir(context: Context, path: String?) {
        getPrefs(context).edit().apply {
            if (path.isNullOrBlank()) remove(KEY_CUSTOM_VIDEO) else putString(KEY_CUSTOM_VIDEO, path)
        }.apply()
        ensureDirectories(context)
    }

    /** Si la canequita de la biblioteca pide confirmar. Al borrar varios siempre se pregunta. */
    fun asksBeforeDelete(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_ASK_BEFORE_DELETE, true)

    fun setAsksBeforeDelete(context: Context, ask: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_ASK_BEFORE_DELETE, ask).apply()
    }

    fun ensureDirectories(context: Context): Boolean {
        val audio = getAudioDir(context)
        val video = getVideoDir(context)
        val root = defaultRootDir
        return (root.exists() || root.mkdirs()) &&
            (audio.exists() || audio.mkdirs()) &&
            (video.exists() || video.mkdirs())
    }

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }
}

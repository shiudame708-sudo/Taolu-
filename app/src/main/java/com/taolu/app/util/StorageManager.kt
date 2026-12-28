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
    private const val KEY_CUSTOM_ROOT = "custom_root_path"

    val defaultRootDir: File
        get() = File(Environment.getExternalStorageDirectory(), "Taolu")

    fun getRootDir(context: Context): File {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val customPath = prefs.getString(KEY_CUSTOM_ROOT, null)
        return if (!customPath.isNullOrBlank()) File(customPath) else defaultRootDir
    }

    fun setCustomRootPath(context: Context, path: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_ROOT, path)
            .apply()
        ensureDirectories(context)
    }

    fun getVideoDir(context: Context): File = File(getRootDir(context), "Video")

    fun getAudioDir(context: Context): File = File(getRootDir(context), "Audio")

    fun ensureDirectories(context: Context): Boolean {
        val root = getRootDir(context)
        val video = getVideoDir(context)
        val audio = getAudioDir(context)
        return (root.exists() || root.mkdirs()) &&
            (video.exists() || video.mkdirs()) &&
            (audio.exists() || audio.mkdirs())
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

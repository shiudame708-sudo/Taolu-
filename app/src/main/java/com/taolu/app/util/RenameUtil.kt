/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.util

import android.content.Context
import java.io.File

object RenameUtil {

    /**
     * Renombra el archivo en disco y reescribe el tag `title` interno usando ffmpeg (sin recodificar).
     * Devuelve el archivo nuevo o null si algo falla.
     */
    fun renameAndRetag(context: Context, file: File, newName: String): File? {
        val cleanName = newName.trim().ifEmpty { return null }
        val ext = file.extension
        val finalName = if (cleanName.endsWith(".$ext", ignoreCase = true)) cleanName
        else "$cleanName.$ext"
        val target = File(file.parentFile, finalName)
        if (target.exists() && target.absolutePath != file.absolutePath) {
            return null
        }

        val ffmpegPath = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath
        val tempOut = File(file.parentFile, ".taolu_retag_${System.nanoTime()}.$ext")

        val ffmpegOk = runCatching {
            val cmd = listOf(
                ffmpegPath,
                "-y",
                "-i", file.absolutePath,
                "-metadata", "title=$cleanName",
                "-codec", "copy",
                tempOut.absolutePath,
            )
            val process = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            exit == 0 && tempOut.exists() && tempOut.length() > 0L
        }.getOrDefault(false)

        return if (ffmpegOk) {
            runCatching {
                if (target.exists()) target.delete()
                if (!tempOut.renameTo(target)) {
                    tempOut.delete()
                    return null
                }
                if (file.exists() && file.absolutePath != target.absolutePath) file.delete()
                target
            }.getOrNull()
        } else {
            runCatching {
                if (tempOut.exists()) tempOut.delete()
                if (target.exists() && target.absolutePath != file.absolutePath) return null
                if (file.renameTo(target)) target else null
            }.getOrNull()
        }
    }
}

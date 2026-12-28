/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.cookies

import android.content.Context
import android.webkit.CookieManager as WebCookieManager
import java.io.File

object CookieManager {

    const val COOKIES_FILE_NAME = "cookies.txt"

    private val COOKIE_URLS = listOf(
        "https://www.youtube.com",
        "https://youtube.com",
        "https://m.youtube.com",
        "https://accounts.google.com",
        "https://www.google.com",
    )

    fun getCookiesFile(context: Context): File =
        File(context.filesDir, COOKIES_FILE_NAME)

    fun hasCookies(context: Context): Boolean {
        val file = getCookiesFile(context)
        return file.exists() && file.length() > 0L
    }

    fun saveCookies(context: Context): Boolean {
        return try {
            val webCookieManager = WebCookieManager.getInstance()
            webCookieManager.flush()

            val entries = mutableListOf<String>()
            val seenNames = mutableSetOf<String>()

            for (url in COOKIE_URLS) {
                val cookieString = webCookieManager.getCookie(url)
                if (cookieString.isNullOrBlank()) continue

                val domain = if (url.contains("youtube.com")) ".youtube.com" else ".google.com"

                for (rawPart in cookieString.split(";")) {
                    val part = rawPart.trim()
                    if (part.isEmpty()) continue
                    val eqIndex = part.indexOf('=')
                    if (eqIndex <= 0) continue

                    val name = part.substring(0, eqIndex).trim()
                    val value = part.substring(eqIndex + 1).trim()
                    if (name.isEmpty()) continue

                    if (seenNames.add(name)) {
                        entries.add(
                            listOf(
                                domain,
                                "TRUE",
                                "/",
                                "TRUE",
                                "0",
                                name,
                                value,
                            ).joinToString("\t"),
                        )
                    }
                }
            }

            if (entries.isEmpty()) return false

            val file = getCookiesFile(context)
            file.parentFile?.mkdirs()

            val content = buildString {
                appendLine("# Netscape HTTP Cookie File")
                entries.forEach { appendLine(it) }
            }

            file.writeText(content, Charsets.UTF_8)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun clearCookies(context: Context) {
        val file = getCookiesFile(context)
        if (file.exists()) {
            file.delete()
        }
    }
}

/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 * Adapted from NewPipe (GPL-3.0).
 */
package com.taolu.app.potoken

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class TaoluPoTokenResult(
    val visitorData: String,
    val playerPot: String,
    val streamingPot: String,
)

object PoTokenProviderImpl {
    private const val TAG = "PoTokenProviderImpl"
    private const val PO_TOKEN_TIMEOUT_SECONDS = 30L

    private val webViewSupported: Boolean by lazy {
        runCatching {
            WebView.getCurrentWebViewPackage() != null
        }.getOrDefault(false)
    }
    private var webViewBadImpl = false

    private val lock = Any()
    private var webPoTokenVisitorData: String? = null
    private var webPoTokenStreamingPot: String? = null
    private var webPoTokenGenerator: PoTokenGenerator? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun getWebClientPoToken(videoId: String, context: Context): TaoluPoTokenResult? {
        if (!webViewSupported || webViewBadImpl) return null
        return try {
            getWebClientPoTokenInternal(videoId, context, forceRecreate = false)
        } catch (e: RuntimeException) {
            when (val cause = e.cause) {
                is BadWebViewException -> {
                    Log.e(TAG, "WebView broken", e)
                    webViewBadImpl = true
                    null
                }
                null -> throw e
                else -> throw cause
            }
        }
    }

    private fun getWebClientPoTokenInternal(
        videoId: String,
        context: Context,
        forceRecreate: Boolean,
    ): TaoluPoTokenResult {
        data class Quad(
            val generator: PoTokenGenerator,
            val visitorData: String,
            val streamingPot: String,
            val recreated: Boolean,
        )

        val (generator, visitorData, streamingPot, recreated) = synchronized(lock) {
            val shouldRecreate = webPoTokenGenerator == null || forceRecreate ||
                webPoTokenGenerator!!.isExpired()

            if (shouldRecreate) {
                webPoTokenVisitorData = fetchVisitorData()
                webPoTokenGenerator?.let {
                    Handler(Looper.getMainLooper()).post { it.close() }
                }
                webPoTokenGenerator = PoTokenWebView
                    .newPoTokenGenerator(context)
                    .timeout(PO_TOKEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .blockingGet()
                webPoTokenStreamingPot = webPoTokenGenerator!!
                    .generatePoToken(webPoTokenVisitorData!!)
                    .timeout(PO_TOKEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .blockingGet()
            }

            Quad(
                webPoTokenGenerator!!,
                webPoTokenVisitorData!!,
                webPoTokenStreamingPot!!,
                shouldRecreate,
            )
        }

        val playerPot = try {
            generator.generatePoToken(videoId)
                .timeout(PO_TOKEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .blockingGet()
        } catch (t: Throwable) {
            if (recreated) throw t
            Log.e(TAG, "Failed to obtain poToken, retrying", t)
            return getWebClientPoTokenInternal(videoId, context, forceRecreate = true)
        }

        return TaoluPoTokenResult(
            visitorData = visitorData,
            playerPot = playerPot,
            streamingPot = streamingPot,
        )
    }

    private fun fetchVisitorData(): String {
        val body = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20250101.00.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
        }.toString()

        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
            .header("Content-Type", "application/json")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.3"
            )
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        val response = httpClient.newCall(request).execute()
        val responseBody = response.body?.string() ?: ""
        if (!response.isSuccessful) {
            throw PoTokenException("visitor_id failed: HTTP ${response.code}")
        }
        val json = JSONObject(responseBody)
        val fromContext = json
            .optJSONObject("responseContext")
            ?.optString("visitorData")
            .orEmpty()
        val fromRoot = json.optString("visitorData")
        return fromContext.ifEmpty { fromRoot }.ifEmpty {
            val snippet = responseBody.take(200).replace("\n", " ")
            throw PoTokenException("visitorData missing in response: $snippet")
        }
    }
}

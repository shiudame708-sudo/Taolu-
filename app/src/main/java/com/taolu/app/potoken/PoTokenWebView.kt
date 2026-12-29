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
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.core.SingleEmitter
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import java.time.Instant
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class PoTokenWebView private constructor(
    context: Context,
    private val generatorEmitter: SingleEmitter<PoTokenGenerator>
) : PoTokenGenerator {
    private val webView = WebView(context)
    private val disposables = CompositeDisposable()
    private val poTokenEmitters = mutableListOf<Pair<String, SingleEmitter<String>>>()
    private lateinit var expirationInstant: Instant

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    init {
        val webViewSettings = webView.settings
        webViewSettings.javaScriptEnabled = true
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(webViewSettings, false)
        }
        webViewSettings.userAgentString = USER_AGENT
        webViewSettings.blockNetworkLoads = true

        webView.addJavascriptInterface(this, JS_INTERFACE)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.message().contains("Uncaught")) {
                    val fmt = "\"${m.message()}\", source: ${m.sourceId()} (${m.lineNumber()})"
                    val exception = BadWebViewException(fmt)
                    Log.e(TAG, "This WebView implementation is broken: $fmt")
                    onInitializationErrorCloseAndCancel(exception)
                    popAllPoTokenEmitters().forEach { (_, emitter) -> emitter.onError(exception) }
                }
                return super.onConsoleMessage(m)
            }
        }
    }

    private fun loadHtmlAndObtainBotguard(context: Context) {
        disposables.add(
            Single.fromCallable {
                val html = context.assets.open("po_token.html").bufferedReader()
                    .use { it.readText() }
                return@fromCallable html
            }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { html ->
                        webView.loadDataWithBaseURL(
                            "https://www.youtube.com",
                            html.replaceFirst(
                                "</script>",
                                "\n$JS_INTERFACE.downloadAndRunBotguard()</script>"
                            ),
                            "text/html",
                            "utf-8",
                            null
                        )
                    },
                    this::onInitializationErrorCloseAndCancel
                )
        )
    }

    @JavascriptInterface
    fun downloadAndRunBotguard() {
        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/Create",
            "[ \"$REQUEST_KEY\" ]"
        ) { responseBody ->
            val parsedChallengeData = parseChallengeData(responseBody)
            webView.evaluateJavascript(
                """try {
                    data = $parsedChallengeData
                    runBotGuard(data).then(function (result) {
                        this.webPoSignalOutput = result.webPoSignalOutput
                        $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                    }, function (error) {
                        $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                    })
                } catch (error) {
                    $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                }""",
                null
            )
        }
    }

    @JavascriptInterface
    fun onJsInitializationError(error: String) {
        Log.e(TAG, "Initialization error from JavaScript: $error")
        onInitializationErrorCloseAndCancel(buildExceptionForJsError(error))
    }

    @JavascriptInterface
    fun onRunBotguardResult(botguardResponse: String) {
        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/GenerateIT",
            "[ \"$REQUEST_KEY\", \"$botguardResponse\" ]"
        ) { responseBody ->
            val (integrityTokenLiteral, expirationTimeInSeconds) =
                parseIntegrityTokenData(responseBody)
            expirationInstant = Instant.now().plusSeconds(expirationTimeInSeconds - 600)

            webView.evaluateJavascript(
                "this.integrityToken = $integrityTokenLiteral"
            ) {
                generatorEmitter.onSuccess(this)
            }
        }
    }

    override fun generatePoToken(identifier: String): Single<String> = Single.create { emitter ->
        runOnMainThread(emitter) {
            addPoTokenEmitter(identifier, emitter)
            val u8Identifier = stringToU8(identifier)
            webView.evaluateJavascript(
                """try {
                        identifier = "$identifier"
                        u8Identifier = $u8Identifier
                        poTokenU8 = obtainPoToken(webPoSignalOutput, integrityToken, u8Identifier)
                        poTokenU8String = ""
                        for (i = 0; i < poTokenU8.length; i++) {
                            if (i != 0) poTokenU8String += ","
                            poTokenU8String += poTokenU8[i]
                        }
                        $JS_INTERFACE.onObtainPoTokenResult(identifier, poTokenU8String)
                    } catch (error) {
                        $JS_INTERFACE.onObtainPoTokenError(identifier, error + "\n" + error.stack)
                    }"""
            ) {}
        }
    }

    @JavascriptInterface
    fun onObtainPoTokenError(identifier: String, error: String) {
        Log.e(TAG, "obtainPoToken error from JavaScript: $error")
        popPoTokenEmitter(identifier)?.onError(buildExceptionForJsError(error))
    }

    @JavascriptInterface
    fun onObtainPoTokenResult(identifier: String, poTokenU8: String) {
        val poToken = try {
            u8ToBase64(poTokenU8)
        } catch (t: Throwable) {
            popPoTokenEmitter(identifier)?.onError(t)
            return
        }
        popPoTokenEmitter(identifier)?.onSuccess(poToken)
    }

    override fun isExpired(): Boolean {
        return Instant.now().isAfter(expirationInstant)
    }

    private fun addPoTokenEmitter(identifier: String, emitter: SingleEmitter<String>) {
        synchronized(poTokenEmitters) {
            poTokenEmitters.add(Pair(identifier, emitter))
        }
    }

    private fun popPoTokenEmitter(identifier: String): SingleEmitter<String>? {
        return synchronized(poTokenEmitters) {
            poTokenEmitters.indexOfFirst { it.first == identifier }.takeIf { it >= 0 }?.let {
                poTokenEmitters.removeAt(it).second
            }
        }
    }

    private fun popAllPoTokenEmitters(): List<Pair<String, SingleEmitter<String>>> {
        return synchronized(poTokenEmitters) {
            val result = poTokenEmitters.toList()
            poTokenEmitters.clear()
            result
        }
    }

    private fun makeBotguardServiceRequest(
        url: String,
        data: String,
        handleResponseBody: (String) -> Unit
    ) {
        disposables.add(
            Single.fromCallable {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json+protobuf")
                    .header("x-goog-api-key", GOOGLE_API_KEY)
                    .header("x-user-agent", "grpc-web-javascript/0.1")
                    .post(data.toRequestBody("application/json+protobuf".toMediaType()))
                    .build()
                val response = httpClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    throw PoTokenException("Invalid response code: ${response.code}")
                }
                response.body?.string() ?: ""
            }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { responseBody ->
                        // Una excepción aquí no la captura RxJava: iría al manejador global de errores.
                        try {
                            handleResponseBody(responseBody)
                        } catch (t: Throwable) {
                            onInitializationErrorCloseAndCancel(t)
                        }
                    },
                    this::onInitializationErrorCloseAndCancel
                )
        )
    }

    /**
     * La respuesta de /api/jnn/v1/Create es un array JSON serializado entre comillas,
     * con el challenge como primer elemento (string JSON). Se parsea con JSONArray y
     * se devuelve el literal JS listo para inyectar.
     */
    private fun parseChallengeData(responseBody: String): String {
        val root = JSONArray(responseBody)
        if (root.length() == 0) throw PoTokenException("Empty challenge response")

        val first = root.opt(0)
        val challengeJson = when (first) {
            is JSONObject -> first
            is JSONArray -> first
            is String -> {
                val trimmed = first.trim()
                when {
                    trimmed.startsWith("{") -> JSONObject(trimmed)
                    trimmed.startsWith("[") -> JSONArray(trimmed)
                    else -> throw PoTokenException(
                        "Unexpected challenge element: ${trimmed.take(80)}"
                    )
                }
            }
            else -> throw PoTokenException("Unexpected challenge element type")
        }
        return challengeJson.toString()
    }

    /**
     * La respuesta de /api/jnn/v1/GenerateIT es un array JSON:
     * [ "<token>" , <expirationSeconds> ] (o con más elementos).
     * Se devuelve el token como literal JS y la expiración en segundos.
     */
    private fun parseIntegrityTokenData(responseBody: String): Pair<String, Long> {
        val root = JSONArray(responseBody)
        if (root.length() == 0) throw PoTokenException("Empty integrity token response")

        val first = root.opt(0)
        val tokenLiteral: String = when (first) {
            is JSONObject, is JSONArray -> first.toString()
            is String -> {
                val trimmed = first.trim()
                if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                    trimmed
                } else {
                    JSONObject.quote(trimmed)
                }
            }
            is Number -> first.toString()
            else -> throw PoTokenException("Unexpected integrity token element type")
        }

        var expiration: Long? = null
        for (i in 0 until root.length()) {
            val v = root.opt(i)
            if (v is Number) {
                expiration = v.toLong()
                break
            }
        }
        return Pair(tokenLiteral, expiration ?: 3600L)
    }

    private fun stringToU8(s: String): String {
        val bytes = s.toByteArray(Charsets.UTF_8)
        return bytes.joinToString(prefix = "new Uint8Array([", postfix = "])") { (it.toInt() and 0xFF).toString() }
    }

    private fun u8ToBase64(u8: String): String {
        val bytes = u8.split(",").map { it.trim().toInt().toByte() }.toByteArray()
        return android.util.Base64.encodeToString(
            bytes,
            android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING
        )
    }

    private fun onInitializationErrorCloseAndCancel(error: Throwable) {
        runOnMainThread(generatorEmitter) {
            close()
            // tryOnError: si ya venció el timeout, onError() terminaría en el manejador global.
            generatorEmitter.tryOnError(error)
        }
    }

    @MainThread
    override fun close() {
        disposables.dispose()
        webView.clearHistory()
        webView.clearCache(true)
        webView.loadUrl("about:blank")
        webView.onPause()
        webView.removeAllViews()
        webView.destroy()
    }

    companion object : PoTokenGenerator.Factory {
        private val TAG = PoTokenWebView::class.simpleName
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.3"
        private const val JS_INTERFACE = "PoTokenWebView"

        override fun newPoTokenGenerator(context: Context): Single<PoTokenGenerator> = Single.create { emitter ->
            runOnMainThread(emitter) {
                val potWv = PoTokenWebView(context, emitter)
                potWv.loadHtmlAndObtainBotguard(context)
                emitter.setDisposable(potWv.disposables)
            }
        }

        private fun runOnMainThread(
            emitterIfPostFails: SingleEmitter<out Any>,
            runnable: Runnable
        ) {
            if (!Handler(Looper.getMainLooper()).post(runnable)) {
                emitterIfPostFails.onError(PoTokenException("Could not run on main thread"))
            }
        }
    }
}

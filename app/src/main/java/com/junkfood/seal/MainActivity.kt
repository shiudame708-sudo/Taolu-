/*
 * Forked from Seal (GPL-3.0) by junkfood02.
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.junkfood.seal

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.SettingsProvider
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.matchUrlFromSharedText
import com.junkfood.seal.util.setLanguage
import com.taolu.app.ui.TaoluNavGraph
import com.taolu.app.ui.component.PermissionGate
import com.taolu.app.ui.component.UpdateDialog
import com.taolu.app.ui.screen.WelcomeScreen
import com.taolu.app.ui.theme.TaoluTheme
import com.taolu.app.util.AppUpdater
import com.taolu.app.util.Welcome
import com.taolu.app.util.WelcomeStep
import kotlinx.coroutines.runBlocking
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.compose.KoinContext

class MainActivity : AppCompatActivity() {
    private val dialogViewModel: DownloadDialogViewModel by viewModel()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT < 33) {
            runBlocking { setLanguage(PreferenceUtil.getLocaleFromPreference()) }
        }
        enableEdgeToEdge()

        context = this.baseContext
        setContent {
            KoinContext {
                val windowSizeClass = calculateWindowSizeClass(this)
                SettingsProvider(windowWidthSizeClass = windowSizeClass.widthSizeClass) {
                    TaoluTheme(darkTheme = LocalDarkTheme.current.isDarkTheme()) {
                        TaoluContent()
                    }
                }
            }
        }
    }

    @Composable
    private fun TaoluContent() {
        var step by remember { mutableStateOf(Welcome.step(this)) }
        var hasPermissions by remember { mutableStateOf(false) }

        fun goTo(next: WelcomeStep) {
            Welcome.save(this, next)
            step = next
        }

        // Primero el idioma, para que lo demás ya se lea en el que se eligió
        if (step == WelcomeStep.LANGUAGE) {
            WelcomeScreen(onContinue = { goTo(WelcomeStep.GUIDE_QUESTION) })
            return
        }
        PermissionGate(onPermissionsReady = { hasPermissions = true })
        TaoluNavGraph(
            asksForGuide = hasPermissions && step == WelcomeStep.GUIDE_QUESTION,
            onGuideAnswered = { goTo(WelcomeStep.DONE) },
        )
        // Después de la bienvenida, para no juntar dos avisos
        if (step == WelcomeStep.DONE && hasPermissions) {
            LaunchedEffect(Unit) { AppUpdater.checkOnOpen(this@MainActivity) }
        }
        UpdateDialog()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.getSharedURL()
        if (url != null) {
            dialogViewModel.postAction(DownloadDialogViewModel.Action.ShowSheet(listOf(url)))
        }
    }

    private fun Intent.getSharedURL(): String? {
        val intent = this

        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.dataString
            }

            Intent.ACTION_SEND -> {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedContent ->
                    intent.removeExtra(Intent.EXTRA_TEXT)
                    matchUrlFromSharedText(sharedContent).also { matchedUrl ->
                        if (sharedUrlCached != matchedUrl) {
                            sharedUrlCached = matchedUrl
                        }
                    }
                }
            }

            else -> {
                null
            }
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private var sharedUrlCached = ""
    }
}

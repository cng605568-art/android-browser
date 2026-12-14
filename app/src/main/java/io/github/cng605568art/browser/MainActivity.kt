// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser

import android.app.SearchManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.util.Patterns
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.input.KeyboardShortcutHandler
import io.github.cng605568art.browser.ui.BrowserScreen
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.Screen
import io.github.cng605568art.browser.ui.theme.BrowserTheme
import io.github.cng605568art.browser.ui.theme.isDarkTheme

class MainActivity : ComponentActivity() {

    private val container: AppContainer
        get() = (application as BrowserApplication).container

    private lateinit var ui: BrowserUiController

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ui = BrowserUiController(container)

        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val dark = isDarkTheme(settings)
            LaunchedEffect(dark) {
                // System bar icons follow the browser's theme, not just the system's.
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            BrowserTheme(settings) {
                BrowserScreen(
                    container = container,
                    ui = ui,
                    widthSizeClass = calculateWindowSizeClass(this).widthSizeClass,
                    onFullscreenChange = ::setFullscreen,
                )
            }
        }

        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = KeyboardShortcutHandler.resolve(event)
        if (action != null) {
            ui.perform(action)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // DeX and desktop windows change density and size without recreating the activity.
        container.runtime.configurationChanged(newConfig)
    }

    override fun onStop() {
        super.onStop()
        container.flush()
    }

    private fun setFullscreen(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun handleIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                val isAddon = intent.type == XPI_MIME_TYPE ||
                    (data.scheme == "content" && data.lastPathSegment?.endsWith(".xpi", ignoreCase = true) == true)
                when {
                    isAddon -> {
                        container.extensions.installFromFile(data)
                        ui.openScreen(Screen.ADDONS)
                    }
                    data.scheme == "http" || data.scheme == "https" -> ui.openExternalUrl(data.toString())
                    else -> container.messages.show("This browser can't open ${data.scheme}: links.")
                }
            }
            Intent.ACTION_WEB_SEARCH -> {
                intent.getStringExtra(SearchManager.QUERY)?.takeIf { it.isNotBlank() }?.let(ui::openInput)
            }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
                val matcher = Patterns.WEB_URL.matcher(text)
                ui.openInput(if (matcher.find()) matcher.group() else text)
            }
        }
    }

    private companion object {
        const val XPI_MIME_TYPE = "application/x-xpinstall"
    }
}

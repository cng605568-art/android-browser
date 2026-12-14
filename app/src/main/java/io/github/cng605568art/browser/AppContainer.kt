// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser

import android.app.Application
import io.github.cng605568art.browser.backup.BackupManager
import io.github.cng605568art.browser.bookmarks.BookmarkRepository
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.desktop.DesktopModeManager
import io.github.cng605568art.browser.downloads.DownloadController
import io.github.cng605568art.browser.extensions.ExtensionManager
import io.github.cng605568art.browser.permissions.PermissionBroker
import io.github.cng605568art.browser.permissions.SitePermissionDelegate
import io.github.cng605568art.browser.prompts.GeckoPromptDelegate
import io.github.cng605568art.browser.prompts.PromptController
import io.github.cng605568art.browser.search.SearchEngineManager
import io.github.cng605568art.browser.settings.BrowserSettings
import io.github.cng605568art.browser.settings.SettingsRepository
import io.github.cng605568art.browser.settings.ThemeMode
import io.github.cng605568art.browser.tabs.FaviconLoader
import io.github.cng605568art.browser.tabs.TabRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

/** Creates the browser's long-lived parts once per process and wires them together. */
class AppContainer(application: Application) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val messages = UserMessages()
    val settings = SettingsRepository(application, scope, messages)
    val runtime: GeckoRuntime = GeckoRuntime.create(application, runtimeSettings(settings.current))
    val prompts = PromptController()
    val permissions = PermissionBroker(application)
    val desktopMode = DesktopModeManager(settings)
    val searchEngines = SearchEngineManager(settings, runtime, scope)
    val bookmarks = BookmarkRepository(application, scope, messages)
    val downloads = DownloadController(application, messages, permissions)
    val favicons = FaviconLoader(runtime)
    val tabs = TabRepository(
        context = application,
        runtime = runtime,
        scope = scope,
        desktopMode = desktopMode,
        favicons = favicons,
        promptDelegate = GeckoPromptDelegate(application, prompts, messages),
        permissionDelegate = SitePermissionDelegate(prompts, permissions),
        downloads = downloads,
        messages = messages,
    )
    val extensions = ExtensionManager(application, runtime, scope, tabs, prompts, messages)
    val backup = BackupManager(application, settings, bookmarks)

    init {
        tabs.restore()
        extensions.start()
        keepRuntimeInSync()
    }

    /** Saves everything immediately, for when the browser leaves the screen. */
    fun flush() {
        tabs.flush()
        scope.launch {
            settings.flush()
            bookmarks.flush()
        }
    }

    private fun keepRuntimeInSync() {
        scope.launch {
            settings.settings.map { it.theme }.distinctUntilChanged().collect { theme ->
                runtime.settings.setPreferredColorScheme(colorScheme(theme))
            }
        }
        scope.launch {
            settings.settings.map { it.httpsOnly }.distinctUntilChanged().collect { httpsOnly ->
                runtime.settings.setAllowInsecureConnections(insecureConnections(httpsOnly))
            }
        }
    }

    private fun runtimeSettings(current: BrowserSettings): GeckoRuntimeSettings =
        GeckoRuntimeSettings.Builder()
            .aboutConfigEnabled(true)
            // Lets addons.mozilla.org install add-ons with its "Add to Firefox" button.
            .extensionsWebAPIEnabled(true)
            .consoleOutput(BuildConfig.DEBUG)
            .remoteDebuggingEnabled(false)
            .globalPrivacyControlEnabled(true)
            .preferredColorScheme(colorScheme(current.theme))
            .allowInsecureConnections(insecureConnections(current.httpsOnly))
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
                    .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                    // Total Cookie Protection: every site gets its own cookie jar.
                    .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                    .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                    .build(),
            )
            .build()

    private fun colorScheme(theme: ThemeMode): Int = when (theme) {
        ThemeMode.SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
        ThemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        ThemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
    }

    private fun insecureConnections(httpsOnly: Boolean): Int =
        if (httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL
}

// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser

import android.app.Application
import android.os.Build
import android.util.Log
import io.github.cng605568art.browser.core.CrashReports
import java.io.File

/**
 * Process entry point. GeckoView runs web content in extra processes of this same app, and
 * Android creates an Application object in each of them, so the browser (GeckoRuntime, tabs,
 * the bundled uBlock Origin) is only started in the main process.
 */
class BrowserApplication : Application() {

    private var appContainer: AppContainer? = null

    /**
     * Set when the browser failed to start. MainActivity then shows this report, with copy and
     * share buttons, instead of the app closing before any window appears.
     */
    var startupFailure: String? = null
        private set

    val container: AppContainer
        get() = checkNotNull(appContainer) {
            "AppContainer is only available in the main process, not in \"${currentProcessName()}\""
        }

    override fun onCreate() {
        super.onCreate()
        if (currentProcessName() != packageName) return
        CrashReports.install(this)
        try {
            appContainer = AppContainer(this)
        } catch (e: Exception) {
            reportStartupFailure(e)
        } catch (e: LinkageError) {
            // Includes ExceptionInInitializerError and UnsatisfiedLinkError (missing native code).
            reportStartupFailure(e)
        }
    }

    private fun reportStartupFailure(error: Throwable) {
        Log.e(TAG, "The browser failed to start", error)
        startupFailure = CrashReports.format(error, "The browser failed to start")
    }

    private fun currentProcessName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            File("/proc/self/cmdline").readText().trimEnd('\u0000')
        }

    private companion object {
        const val TAG = "BrowserApplication"
    }
}

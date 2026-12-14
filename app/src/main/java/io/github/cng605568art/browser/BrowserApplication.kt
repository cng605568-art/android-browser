// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser

import android.app.Application
import android.os.Build
import java.io.File

/**
 * Process entry point. GeckoView runs web content in extra processes of this same app, and
 * Android creates an Application object in each of them, so the browser (GeckoRuntime, tabs,
 * the bundled uBlock Origin) is only started in the main process.
 */
class BrowserApplication : Application() {

    private var appContainer: AppContainer? = null

    val container: AppContainer
        get() = checkNotNull(appContainer) {
            "AppContainer is only available in the main process, not in \"${currentProcessName()}\""
        }

    override fun onCreate() {
        super.onCreate()
        if (currentProcessName() == packageName) {
            appContainer = AppContainer(this)
        }
    }

    private fun currentProcessName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            File("/proc/self/cmdline").readText().trimEnd('\u0000')
        }
}

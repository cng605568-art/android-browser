// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.tabs

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URISyntaxException

/** Hands links the browser can't show itself (tel:, mailto:, intent:, market:…) to other apps. */
internal object ExternalLinks {

    sealed interface Result {
        data object Opened : Result
        data class Fallback(val url: String) : Result
        data class NoApp(val reason: String) : Result
    }

    fun open(context: Context, uri: String): Result {
        val intent = try {
            if (uri.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply {
                    // Never let a web page target a specific component or our own private screens.
                    component = null
                    selector = null
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE)
            }
        } catch (e: URISyntaxException) {
            return Result.NoApp("The link is malformed.")
        }
        if (intent.`package` == context.packageName) {
            return Result.NoApp("The link points back to this browser.")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Result.Opened
        } catch (e: ActivityNotFoundException) {
            val fallback = intent.getStringExtra("browser_fallback_url")
            if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
                Result.Fallback(fallback)
            } else {
                Result.NoApp("No installed app can open this link.")
            }
        }
    }
}

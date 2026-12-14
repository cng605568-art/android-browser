// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.tabs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import io.github.cng605568art.browser.core.await
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError

/**
 * Fetches each site's /favicon.ico once, without cookies, through Gecko's own network stack.
 * Sites without one get a letter tile in the UI instead.
 */
class FaviconLoader(runtime: GeckoRuntime) {

    private val executor = GeckoWebExecutor(runtime)
    private val cache = LruCache<String, Bitmap>(96)
    private val missing = HashSet<String>()

    /** Must be called from the main thread. Returns null when the site has no usable icon. */
    suspend fun load(pageUrl: String): Bitmap? {
        val uri = Uri.parse(pageUrl)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val origin = "$scheme://${uri.encodedAuthority ?: return null}"
        cache.get(origin)?.let { return it }
        if (origin in missing) return null

        val icon = fetch("$origin/favicon.ico")
        if (icon == null) missing += origin else cache.put(origin, icon)
        return icon
    }

    private suspend fun fetch(url: String): Bitmap? {
        val request = WebRequest.Builder(url).header("Accept", "image/*").build()
        val response = try {
            executor.fetch(request, GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).await()
        } catch (e: WebRequestError) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (response == null || response.statusCode !in 200..299) return null
        val body = response.body ?: return null
        return withContext(Dispatchers.IO) {
            try {
                body.use { BitmapFactory.decodeStream(it) }?.let(::scaled)
            } catch (e: IOException) {
                null
            }
        }
    }

    private fun scaled(bitmap: Bitmap): Bitmap {
        val max = 64
        if (bitmap.width <= max && bitmap.height <= max) return bitmap
        return Bitmap.createScaledBitmap(bitmap, max, max, true)
    }
}

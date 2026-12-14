// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.tabs

import android.text.TextUtils
import android.util.Base64
import org.mozilla.geckoview.WebRequestError

/** Builds the page shown when a site can't be loaded, as a data: URI handed back to Gecko. */
internal object ErrorPages {

    fun create(uri: String?, error: WebRequestError): String {
        val (title, explanation) = describe(error)
        val target = uri.orEmpty()
        val safeTarget = TextUtils.htmlEncode(target)
        val retry = if (target.startsWith("http://") || target.startsWith("https://")) {
            """<a class="button" href="$safeTarget">Try again</a>"""
        } else {
            ""
        }
        val html = """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${TextUtils.htmlEncode(title)}</title>
            <style>
              :root { color-scheme: light dark; --fg: #1a1b1e; --muted: #5b5e66; --line: #e2e3e7; --accent: #c2550e; }
              @media (prefers-color-scheme: dark) { :root { --fg: #e8e8ea; --muted: #a1a3a9; --line: #2a2c31; --accent: #ff9a52; } body { background: #000; } }
              body { font: 15px/1.5 system-ui, sans-serif; color: var(--fg); margin: 0; padding: 12vh 24px; }
              main { max-width: 560px; margin: 0 auto; }
              h1 { font-size: 20px; font-weight: 600; margin: 0 0 8px; }
              p { color: var(--muted); margin: 0 0 16px; }
              code { display: block; font-size: 12px; color: var(--muted); border-top: 1px solid var(--line); padding-top: 12px; margin-top: 24px; word-break: break-all; }
              .button { display: inline-block; padding: 10px 16px; min-height: 28px; border-radius: 6px; background: var(--accent); color: #fff; text-decoration: none; font-weight: 600; }
            </style></head>
            <body><main>
              <h1>${TextUtils.htmlEncode(title)}</h1>
              <p>${TextUtils.htmlEncode(explanation)}</p>
              $retry
              <code>$safeTarget<br>Error ${error.code} (category ${error.category})</code>
            </main></body></html>
        """.trimIndent()
        return "data:text/html;charset=utf-8;base64," + Base64.encodeToString(html.toByteArray(), Base64.NO_WRAP)
    }

    private fun describe(error: WebRequestError): Pair<String, String> = when (error.code) {
        WebRequestError.ERROR_UNKNOWN_HOST ->
            "Server not found" to "The address may be misspelled, or the site may no longer exist."
        WebRequestError.ERROR_CONNECTION_REFUSED ->
            "Connection refused" to "The site is not accepting connections. It may be down or blocked by a firewall."
        WebRequestError.ERROR_NET_TIMEOUT ->
            "The connection timed out" to "The site took too long to respond. Check your connection and try again."
        WebRequestError.ERROR_OFFLINE ->
            "You're offline" to "Connect to Wi-Fi or mobile data, then try again."
        WebRequestError.ERROR_NET_RESET, WebRequestError.ERROR_NET_INTERRUPT ->
            "The connection was interrupted" to "The network link was lost while the page loaded."
        WebRequestError.ERROR_SECURITY_BAD_CERT, WebRequestError.ERROR_SECURITY_SSL, WebRequestError.ERROR_BAD_HSTS_CERT ->
            "This connection isn't secure" to "The site's security certificate can't be trusted, so the page was not loaded to protect your data."
        WebRequestError.ERROR_HTTPS_ONLY ->
            "Secure version not available" to "HTTPS-only mode is on and this site doesn't offer a secure connection. You can turn HTTPS-only mode off in Settings."
        WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI, WebRequestError.ERROR_SAFEBROWSING_HARMFUL_URI,
        WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI, WebRequestError.ERROR_SAFEBROWSING_UNWANTED_URI ->
            "Deceptive or harmful site blocked" to "This site has been reported for malware, phishing or unwanted software."
        WebRequestError.ERROR_REDIRECT_LOOP ->
            "Too many redirects" to "The site keeps redirecting in a loop. Clearing its cookies may help."
        WebRequestError.ERROR_LOCAL_NETWORK_ACCESS_DENIED ->
            "Local network access blocked" to "The page tried to reach a device on your local network and was blocked."
        WebRequestError.ERROR_MALFORMED_URI, WebRequestError.ERROR_UNKNOWN_PROTOCOL ->
            "Invalid address" to "The address isn't valid or uses a type of link the browser can't open."
        WebRequestError.ERROR_CONTENT_CRASHED ->
            "The page crashed" to "The page stopped working. Try loading it again."
        WebRequestError.ERROR_FILE_NOT_FOUND, WebRequestError.ERROR_FILE_ACCESS_DENIED ->
            "File not available" to "The file doesn't exist or the browser isn't allowed to read it."
        WebRequestError.ERROR_PORT_BLOCKED ->
            "Port blocked" to "The address uses a network port that browsers block for security."
        else ->
            "Can't open this page" to "Something went wrong while loading the page."
    }
}

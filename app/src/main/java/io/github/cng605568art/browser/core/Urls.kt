// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.core

import android.net.Uri

object Urls {
    const val BLANK = "about:blank"

    private val schemeUrl = Regex("^[a-z][a-z0-9+.-]*://.*", RegexOption.IGNORE_CASE)
    private val schemelessGeckoUrl = Regex("^(about|view-source|data):.+", RegexOption.IGNORE_CASE)
    private val domain = Regex(
        "^[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)*\\.\\p{L}{2,63}\\.?(:\\d{1,5})?([/?#].*)?$",
    )
    private val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?([/?#].*)?$")
    private val ipv6 = Regex("^\\[[0-9a-fA-F:.]+](:\\d{1,5})?([/?#].*)?$")
    private val localName = Regex(
        "^(localhost|[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)*\\.(local|lan|internal|home\\.arpa))(:\\d{1,5})?([/?#].*)?$",
        RegexOption.IGNORE_CASE,
    )

    fun isBlank(url: String?): Boolean = url.isNullOrBlank() || url == BLANK

    /** Lower-case host without a leading "www.", used for per-site rules. */
    fun siteKey(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val host = Uri.parse(url).host ?: return null
        return host.lowercase().removePrefix("www.").ifEmpty { null }
    }

    fun isWeb(url: String?): Boolean {
        val scheme = url?.let { Uri.parse(it).scheme?.lowercase() }
        return scheme == "http" || scheme == "https"
    }

    /** Address bar text: no scheme, no "www.", no trailing slash, for http(s) pages. */
    fun display(url: String): String {
        if (!isWeb(url)) return url
        return url.substringAfter("://")
            .removePrefix("www.")
            .removeSuffix("/")
    }

    /**
     * The URL that address bar input points to, or null when the input is a search. Full URLs and
     * internal pages pass through; things that look like a host get a scheme (http for LAN names
     * and localhost, https otherwise).
     */
    fun directUrl(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (schemeUrl.matches(text) || schemelessGeckoUrl.matches(text)) return text
        if (text.contains(' ')) return null
        if (localName.matches(text) || ipv4.matches(text) || ipv6.matches(text)) return "http://$text"
        if (domain.matches(text)) return "https://$text"
        return null
    }

    /** Address bar input as a URL, falling back to a search with the given engine. */
    fun fromInput(input: String, search: (String) -> String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        return directUrl(text) ?: search(text)
    }
}

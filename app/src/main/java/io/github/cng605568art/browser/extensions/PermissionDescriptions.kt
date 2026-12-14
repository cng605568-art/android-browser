// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.extensions

/** Plain-language versions of WebExtension permissions for the install dialog. */
internal object PermissionDescriptions {

    private val known = mapOf(
        "<all_urls>" to "Access your data for all websites",
        "bookmarks" to "Read and change bookmarks",
        "browserSettings" to "Read and change browser settings",
        "browsingData" to "Clear recent browsing history, cookies and related data",
        "clipboardRead" to "Get data from the clipboard",
        "clipboardWrite" to "Put data in the clipboard",
        "declarativeNetRequest" to "Block content on any page",
        "declarativeNetRequestFeedback" to "Read your browsing history",
        "downloads" to "Download files and read and change the download history",
        "downloads.open" to "Open files downloaded to your device",
        "geolocation" to "Access your location",
        "history" to "Access browsing history",
        "management" to "Monitor add-on usage and manage themes",
        "nativeMessaging" to "Exchange messages with programs other than this browser",
        "notifications" to "Display notifications to you",
        "privacy" to "Read and change privacy settings",
        "proxy" to "Control browser proxy settings",
        "sessions" to "Access recently closed tabs",
        "tabs" to "Access browser tabs",
        "tabHide" to "Hide and show browser tabs",
        "topSites" to "Access browsing history",
        "webNavigation" to "Access browser activity during navigation",
    )

    fun describe(permissions: Array<String>, origins: Array<String>, dataCollection: Array<String>): List<String> {
        val lines = LinkedHashSet<String>()
        permissions.forEach { permission -> known[permission]?.let(lines::add) }
        val allSites = origins.any { it == "<all_urls>" || it.startsWith("*://*/") || it == "http://*/*" || it == "https://*/*" }
        if (allSites) {
            lines += "Access your data for all websites"
        } else {
            origins.mapNotNull(::siteOf).distinct().forEach { lines += "Access your data for $it" }
        }
        if (dataCollection.isNotEmpty()) {
            lines += "Share data with the developer: ${dataCollection.joinToString()}"
        }
        return lines.toList()
    }

    private fun siteOf(pattern: String): String? {
        val host = pattern.substringAfter("://", "").substringBefore('/')
        return host.removePrefix("*.").takeIf { it.isNotEmpty() && it != "*" }
    }
}

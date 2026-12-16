// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.reader

import android.net.Uri
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.tabs.Tab
import io.github.cng605568art.browser.tabs.TabRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

/**
 * Reader view, built like Firefox's: a small built-in extension (assets/extensions/reader)
 * checks each page with Mozilla's Readability library and reports through a native port whether
 * it looks like an article. Opening reader view stores a copy of the page and loads the
 * extension's reader.html, which extracts the article and shows it with its own text settings.
 * Because it's a normal page load, Back returns to the original page.
 */
class ReaderMode(
    private val runtime: GeckoRuntime,
    private val tabs: TabRepository,
    private val messages: UserMessages,
) {
    private val ports = HashMap<Long, WebExtension.Port>()

    private val mutableBaseUrl = MutableStateFlow<String?>(null)

    /** moz-extension://…/ of the reader extension, once it's installed. */
    val baseUrl: StateFlow<String?> = mutableBaseUrl.asStateFlow()

    private val portDelegate = object : WebExtension.PortDelegate {
        override fun onPortMessage(message: Any, port: WebExtension.Port) {
            val json = message as? JSONObject ?: return
            val tab = tabFor(port) ?: return
            when (json.optString("type")) {
                "readerable" -> {
                    val readerable = json.optBoolean("readerable", false)
                    tab.update { it.copy(readerable = readerable) }
                }
                "serialized" -> openReaderPage(tab, json.optString("id"), json.optString("url"))
                "failed" -> messages.show("This page couldn't be prepared for reader view.")
            }
        }

        override fun onDisconnect(port: WebExtension.Port) {
            val entry = ports.entries.firstOrNull { it.value === port } ?: return
            ports.remove(entry.key)
            tabs.find(entry.key)?.update { it.copy(readerable = false) }
        }
    }

    /** Installs or updates the bundled reader extension. Call once at startup. */
    fun start() {
        runtime.webExtensionController.ensureBuiltIn(EXTENSION_URI, EXTENSION_ID).accept(
            { extension -> if (extension != null) attach(extension) },
            { error -> messages.show("Reader view couldn't be loaded: ${error?.message ?: "unknown error"}") },
        )
    }

    /** Opens reader view for the page, or returns to the original page from reader view. */
    fun toggle(tab: Tab) {
        val state = tab.state.value
        val original = originalUrl(state.url, baseUrl.value)
        val port = ports[tab.id]
        when {
            original != null -> if (state.canGoBack) tab.session.goBack() else tab.session.loadUri(original)
            state.readerable && port != null -> port.postMessage(JSONObject().put("action", "serialize"))
            else -> messages.show("Reader view isn't available for this page.")
        }
    }

    private fun attach(extension: WebExtension) {
        mutableBaseUrl.value = extension.metaData.baseUrl
        // Reader view must also work in private tabs.
        if (!extension.metaData.allowedInPrivateBrowsing) {
            runtime.webExtensionController.setAllowedInPrivateBrowsing(extension, true).accept(
                { updated -> updated?.let { mutableBaseUrl.value = it.metaData.baseUrl } },
                { error -> messages.show("Reader view couldn't be turned on for private tabs: ${error?.message}") },
            )
        }
        tabs.addSessionListener { session ->
            session.webExtensionController.setMessageDelegate(extension, SessionMessages(session), NATIVE_APP)
        }
    }

    private fun openReaderPage(tab: Tab, id: String, articleUrl: String) {
        val base = baseUrl.value
        if (base == null || !Urls.isWeb(articleUrl)) {
            messages.show("This page couldn't be prepared for reader view.")
            return
        }
        tab.session.loadUri(readerUrl(base, id, articleUrl))
    }

    private fun tabFor(port: WebExtension.Port): Tab? {
        val id = ports.entries.firstOrNull { it.value === port }?.key ?: return null
        return tabs.find(id)
    }

    /** Receives the native port that the content script opens in each page of one tab. */
    private inner class SessionMessages(private val session: GeckoSession) : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            val tab = tabs.tabFor(session)
            if (tab == null) {
                port.disconnect()
                return
            }
            ports[tab.id] = port
            port.setDelegate(portDelegate)
        }
    }

    companion object {
        const val EXTENSION_ID = "reader@kestrel-browser"
        private const val EXTENSION_URI = "resource://android/assets/extensions/reader/"
        private const val NATIVE_APP = "kestrelReader"
        private const val READER_PAGE = "reader.html"

        fun readerUrl(base: String, id: String, articleUrl: String): String =
            "$base$READER_PAGE?id=${Uri.encode(id)}&url=${Uri.encode(articleUrl)}"

        /** The article's own address when [url] is a reader view page, otherwise null. */
        fun originalUrl(url: String?, base: String?): String? {
            if (url == null || base == null || !url.startsWith(base + READER_PAGE)) return null
            return Uri.parse(url).getQueryParameter("url")?.takeIf { Urls.isWeb(it) }
        }
    }
}

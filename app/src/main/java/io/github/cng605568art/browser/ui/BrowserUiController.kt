// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.core.UserMessage
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.input.ShortcutAction
import io.github.cng605568art.browser.tabs.Tab
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.mozilla.geckoview.GeckoView

enum class Screen { BROWSER, SETTINGS, ADDONS, BOOKMARKS }

/** UI state that outlives individual composables, plus every user action the screens can trigger. */
class BrowserUiController(private val container: AppContainer) {

    var screen by mutableStateOf(Screen.BROWSER)
        private set
    var tabSwitcherOpen by mutableStateOf(false)
        private set
    var menuOpen by mutableStateOf(false)
    var addressEditing by mutableStateOf(false)

    private val focusRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when the address bar should take focus (Ctrl+L, new tab). */
    val addressFocusRequests: SharedFlow<Unit> = focusRequests.asSharedFlow()

    /** The GeckoView showing the selected tab, used for tab-switcher screenshots. */
    var geckoView: GeckoView? = null

    private val tabs get() = container.tabs

    fun perform(action: ShortcutAction) {
        val tab = tabs.current()
        when (action) {
            ShortcutAction.NEW_TAB -> newTab()
            ShortcutAction.CLOSE_TAB -> tab?.let(::closeTab)
            ShortcutAction.REOPEN_CLOSED_TAB -> reopenClosedTab()
            ShortcutAction.NEXT_TAB -> switchTab(+1)
            ShortcutAction.PREVIOUS_TAB -> switchTab(-1)
            ShortcutAction.FOCUS_ADDRESS_BAR -> requestAddressFocus()
            ShortcutAction.RELOAD -> tab?.let { tabs.reload(it) }
            ShortcutAction.HARD_RELOAD -> tab?.let { tabs.reload(it, bypassCache = true) }
            ShortcutAction.BACK -> tab?.session?.goBack()
            ShortcutAction.FORWARD -> tab?.session?.goForward()
        }
    }

    fun openScreen(target: Screen) {
        menuOpen = false
        tabSwitcherOpen = false
        addressEditing = false
        container.extensions.closePopup()
        screen = target
    }

    fun closeScreen() {
        screen = Screen.BROWSER
    }

    fun newTab(url: String = Urls.BLANK) {
        captureThumbnail()
        tabs.newTab(url)
        tabSwitcherOpen = false
        screen = Screen.BROWSER
        if (Urls.isBlank(url)) requestAddressFocus()
    }

    /** Opens a link from another app: reuses an empty tab, otherwise opens a new one. */
    fun openExternalUrl(url: String) {
        val current = tabs.current()
        if (current != null && Urls.isBlank(current.state.value.url) && !current.state.value.loading) {
            tabs.load(current, url)
        } else {
            tabs.newTab(url)
        }
        screen = Screen.BROWSER
        tabSwitcherOpen = false
    }

    fun openInput(text: String) {
        resolve(text)?.let(::openExternalUrl)
    }

    fun closeTab(tab: Tab) {
        tabs.close(tab)
        container.messages.show(UserMessage("Tab closed", "Undo") { tabs.reopenClosedTab() })
    }

    fun reopenClosedTab() {
        if (tabs.reopenClosedTab() == null) container.messages.show("No recently closed tabs")
        tabSwitcherOpen = false
    }

    fun selectTab(tab: Tab) {
        captureThumbnail()
        tabs.select(tab)
        tabSwitcherOpen = false
    }

    fun switchTab(delta: Int) {
        captureThumbnail()
        tabs.selectRelative(delta)
    }

    /** Address bar submit: a URL, a host name or a search. */
    fun navigate(input: String) {
        val url = resolve(input) ?: return
        val tab = tabs.current()
        if (tab == null) tabs.newTab(url) else tabs.load(tab, url)
        addressEditing = false
        geckoView?.requestFocus()
    }

    fun load(url: String) {
        val tab = tabs.current()
        if (tab == null) tabs.newTab(url) else tabs.load(tab, url)
        addressEditing = false
        screen = Screen.BROWSER
    }

    fun openTabSwitcher() {
        captureThumbnail()
        addressEditing = false
        tabSwitcherOpen = true
    }

    fun closeTabSwitcher() {
        tabSwitcherOpen = false
    }

    fun requestAddressFocus() {
        screen = Screen.BROWSER
        tabSwitcherOpen = false
        focusRequests.tryEmit(Unit)
    }

    fun toggleBookmark(tab: Tab) {
        val state = tab.state.value
        if (!Urls.isWeb(state.url)) return
        if (container.bookmarks.isBookmarked(state.url)) {
            container.bookmarks.removeUrl(state.url)
            container.messages.show("Bookmark removed")
        } else {
            container.bookmarks.add(state.url, state.title)
            container.messages.show("Bookmarked")
        }
    }

    /** Opens about:config after a clear warning, as it can break browsing or weaken security. */
    fun openAboutConfig() {
        container.prompts.confirm(
            title = "Open about:config?",
            message = "about:config changes Gecko's internal preferences. Wrong values can break websites, " +
                "weaken security or stop the browser from starting. Only change what you understand.",
            confirmLabel = "I understand, open it",
            destructive = true,
        ) { accepted ->
            if (accepted) newTab("about:config")
        }
    }

    /** Saves a small screenshot of the current tab for the tab switcher. */
    fun captureThumbnail() {
        val view = geckoView ?: return
        val tab = tabs.current() ?: return
        if (!tab.session.isOpen || view.session !== tab.session) return
        view.capturePixels().accept(
            { bitmap -> if (bitmap != null) tab.thumbnail.value = shrink(bitmap) },
            { tab.thumbnail.value = null },
        )
    }

    private fun shrink(bitmap: Bitmap): Bitmap {
        val width = THUMBNAIL_WIDTH_PX
        if (bitmap.width <= width) return bitmap
        val height = (bitmap.height * width.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun resolve(input: String): String? =
        Urls.fromInput(input) { query -> container.searchEngines.current.value.searchUrl(query) }

    private companion object {
        const val THUMBNAIL_WIDTH_PX = 360
    }
}

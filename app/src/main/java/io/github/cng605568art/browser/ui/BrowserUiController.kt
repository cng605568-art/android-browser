// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.core.UserMessage
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.input.ShortcutAction
import io.github.cng605568art.browser.reader.ReaderMode
import io.github.cng605568art.browser.tabs.Tab
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

enum class Screen { BROWSER, SETTINGS, ADDONS, BOOKMARKS, HISTORY, PASSWORDS, SITE_PERMISSIONS }

/** Find in page: which match is highlighted, out of how many. */
data class FindStatus(val current: Int, val total: Int, val found: Boolean)

/** UI state that outlives individual composables, plus every user action the screens can trigger. */
class BrowserUiController(private val container: AppContainer) {

    var screen by mutableStateOf(Screen.BROWSER)
        private set
    private val screenStack = ArrayDeque<Screen>()
    var tabSwitcherOpen by mutableStateOf(false)
        private set
    var menuOpen by mutableStateOf(false)
    var addressEditing by mutableStateOf(false)

    var findOpen by mutableStateOf(false)
        private set
    var findStatus by mutableStateOf<FindStatus?>(null)
        private set
    private var findTab: Tab? = null
    private var findQuery = ""

    /** Saved passwords stay unlocked for a few minutes, and lock when the browser leaves the screen. */
    private var passwordsUnlockedUntil = 0L

    private val focusRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val findFocus = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when the address bar should take focus (Ctrl+L, new tab). */
    val addressFocusRequests: SharedFlow<Unit> = focusRequests.asSharedFlow()

    /** Emits when the find bar should take focus (Ctrl+F while it's already open). */
    val findFocusRequests: SharedFlow<Unit> = findFocus.asSharedFlow()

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
            ShortcutAction.NEW_PRIVATE_TAB -> newTab(private = true)
            ShortcutAction.FIND_IN_PAGE -> openFind()
            ShortcutAction.FIND_NEXT -> if (findOpen) findAgain(backwards = false) else openFind()
            ShortcutAction.FIND_PREVIOUS -> if (findOpen) findAgain(backwards = true) else openFind()
            ShortcutAction.HISTORY -> openScreen(Screen.HISTORY)
            ShortcutAction.READER_VIEW -> toggleReader()
        }
    }

    fun openScreen(target: Screen) {
        closeFind()
        menuOpen = false
        tabSwitcherOpen = false
        addressEditing = false
        container.extensions.closePopup()
        // Screens opened from another screen (Passwords from Settings) return to it on Back.
        if (screen != Screen.BROWSER && screen != target) screenStack.addLast(screen)
        screen = target
    }

    fun closeScreen() {
        screen = screenStack.removeLastOrNull() ?: Screen.BROWSER
    }

    /** Back to the page itself, from any screen. */
    fun showBrowser() {
        screenStack.clear()
        screen = Screen.BROWSER
    }

    /** Opens a tab in the current mode (normal or private) unless [private] says otherwise. */
    fun newTab(url: String = Urls.BLANK, private: Boolean = tabs.inPrivateMode()) {
        captureThumbnail()
        closeFind()
        tabs.newTab(url, private = private)
        tabSwitcherOpen = false
        showBrowser()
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
        showBrowser()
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
        closeFind()
        tabs.select(tab)
        tabSwitcherOpen = false
    }

    fun switchTab(delta: Int) {
        captureThumbnail()
        closeFind()
        tabs.selectRelative(delta)
    }

    /** Switches between normal and private tabs. */
    fun setPrivateMode(private: Boolean) {
        captureThumbnail()
        closeFind()
        tabs.switchMode(private)
        showBrowser()
    }

    fun toggleReader() {
        tabs.current()?.let(container.reader::toggle)
    }

    // region Find in page

    fun openFind() {
        val tab = tabs.current() ?: return
        if (Urls.isBlank(tab.state.value.url)) return
        showBrowser()
        tabSwitcherOpen = false
        menuOpen = false
        addressEditing = false
        if (findTab !== tab) closeFind()
        findTab = tab
        findOpen = true
        findFocus.tryEmit(Unit)
    }

    fun find(query: String) {
        val tab = findTab ?: return
        findQuery = query
        if (query.isEmpty()) {
            tab.session.finder.clear()
            findStatus = null
            return
        }
        search(tab, query, backwards = false)
    }

    fun findAgain(backwards: Boolean) {
        val tab = findTab ?: return
        if (findQuery.isEmpty()) return
        // A null search string repeats the last search in the given direction.
        search(tab, null, backwards)
    }

    fun closeFind() {
        findTab?.let { tab -> if (tab.session.isOpen) tab.session.finder.clear() }
        findTab = null
        findQuery = ""
        findOpen = false
        findStatus = null
    }

    private fun search(tab: Tab, query: String?, backwards: Boolean) {
        val finder = tab.session.finder
        finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL or GeckoSession.FINDER_DISPLAY_DRAW_LINK_OUTLINE
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else GeckoSession.FINDER_FIND_FORWARD
        finder.find(query, flags).accept(
            { result ->
                if (result != null && findTab === tab) findStatus = FindStatus(result.current, result.total, result.found)
            },
            { if (findTab === tab) findStatus = FindStatus(current = 0, total = 0, found = false) },
        )
    }

    // endregion

    fun passwordsUnlocked(): Boolean = SystemClock.elapsedRealtime() < passwordsUnlockedUntil

    fun markPasswordsUnlocked() {
        passwordsUnlockedUntil = SystemClock.elapsedRealtime() + PASSWORDS_UNLOCK_MS
    }

    fun lockPasswords() {
        passwordsUnlockedUntil = 0L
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
        showBrowser()
    }

    fun openTabSwitcher() {
        captureThumbnail()
        closeFind()
        addressEditing = false
        tabSwitcherOpen = true
    }

    fun closeTabSwitcher() {
        tabSwitcherOpen = false
    }

    fun requestAddressFocus() {
        showBrowser()
        tabSwitcherOpen = false
        focusRequests.tryEmit(Unit)
    }

    /** The page's own address; in reader view, the article's address rather than the reader page. */
    fun pageUrl(tab: Tab): String {
        val url = tab.state.value.url
        return ReaderMode.originalUrl(url, container.reader.baseUrl.value) ?: url
    }

    fun toggleBookmark(tab: Tab) {
        val url = pageUrl(tab)
        if (!Urls.isWeb(url)) return
        if (container.bookmarks.isBookmarked(url)) {
            container.bookmarks.removeUrl(url)
            container.messages.show("Bookmark removed")
        } else {
            container.bookmarks.add(url, tab.state.value.title)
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
        const val PASSWORDS_UNLOCK_MS = 5 * 60 * 1000L
    }
}

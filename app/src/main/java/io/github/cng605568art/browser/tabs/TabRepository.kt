// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.tabs

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import io.github.cng605568art.browser.core.JsonFileStore
import io.github.cng605568art.browser.core.UserMessage
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.core.await
import io.github.cng605568art.browser.desktop.DesktopModeManager
import io.github.cng605568art.browser.downloads.DownloadController
import io.github.cng605568art.browser.history.HistoryRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError

/**
 * Owns every open tab and its GeckoSession: creation, selection, closing with an undo stack,
 * restoring tabs after a restart, per-site desktop mode, and links that belong to other apps.
 *
 * Normal and private tabs share one list. The selected tab's kind is the current "mode": tab
 * switching, new tabs and closing stay within it. Private tabs are never written to disk.
 */
@OptIn(FlowPreview::class)
class TabRepository(
    private val context: Context,
    private val runtime: GeckoRuntime,
    private val scope: CoroutineScope,
    private val desktopMode: DesktopModeManager,
    private val favicons: FaviconLoader,
    private val promptDelegate: GeckoSession.PromptDelegate,
    private val permissionDelegate: GeckoSession.PermissionDelegate,
    private val downloads: DownloadController,
    private val history: HistoryRepository,
    private val historyDelegate: GeckoSession.HistoryDelegate,
    private val messages: UserMessages,
) {
    private val store = JsonFileStore(File(context.filesDir, "tabs.json"), PersistedTabs.serializer())
    private val writeLock = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = GeckoWebExecutor(runtime)

    private val mutableTabs = MutableStateFlow<List<Tab>>(emptyList())
    val tabs: StateFlow<List<Tab>> = mutableTabs.asStateFlow()

    private val selected = MutableStateFlow<Long?>(null)
    val selectedId: StateFlow<Long?> = selected.asStateFlow()

    val selectedTab: StateFlow<Tab?> = combine(mutableTabs, selected) { list, id -> list.firstOrNull { it.id == id } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val closedTabs = ArrayDeque<ClosedTab>()
    private val mutableClosedCount = MutableStateFlow(0)
    val closedCount: StateFlow<Int> = mutableClosedCount.asStateFlow()

    private val mutableContextMenu = MutableStateFlow<ContextMenuRequest?>(null)
    val contextMenu: StateFlow<ContextMenuRequest?> = mutableContextMenu.asStateFlow()

    /** The last selected tab of each kind (false = normal, true = private), for switching modes. */
    private val lastSelected = HashMap<Boolean, Long>()

    private val sessionListeners = mutableListOf<(GeckoSession) -> Unit>()
    private val saveRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var nextId = 1L

    init {
        scope.launch { saveRequests.debounce(SAVE_DELAY_MS).collect { saveNow() } }
    }

    /** Lets other parts of the app (add-ons) attach their own delegates to every tab's session. */
    fun addSessionListener(listener: (GeckoSession) -> Unit) {
        sessionListeners += listener
        mutableTabs.value.forEach { listener(it.session) }
    }

    fun current(): Tab? = mutableTabs.value.firstOrNull { it.id == selected.value }

    fun tabFor(session: GeckoSession): Tab? = mutableTabs.value.firstOrNull { it.session === session }

    fun find(id: Long): Tab? = mutableTabs.value.firstOrNull { it.id == id }

    /** True while the selected tab is private. */
    fun inPrivateMode(): Boolean = current()?.isPrivate == true

    // region Startup and persistence

    /** Reopens the tabs from the last run. Their pages load lazily, when each tab is first shown. */
    fun restore() {
        val saved = try {
            store.read()
        } catch (e: IOException) {
            unreadableTabs(e)
        } catch (e: SerializationException) {
            unreadableTabs(e)
        } catch (e: IllegalArgumentException) {
            unreadableTabs(e)
        }
        val entries = saved?.tabs.orEmpty()
        if (entries.isEmpty()) {
            newTab()
            return
        }
        val restored = entries.map { entry ->
            createTab(entry.url, entry.title, entry.pinned, entry.desktopMode, openerId = null, private = false).also { tab ->
                tab.sessionState = GeckoSession.SessionState.fromString(entry.sessionState)
                tab.pendingRestore = true
            }
        }
        mutableTabs.value = pinnedFirst(restored)
        select(restored[saved?.selectedIndex?.coerceIn(restored.indices) ?: 0])
    }

    /** Asks Gecko for fresh history state and writes the tab list now (the app is leaving the screen). */
    fun flush() {
        mutableTabs.value.forEach { if (it.session.isOpen) it.session.flushSessionState() }
        scope.launch { saveNow() }
    }

    internal fun requestSave() {
        saveRequests.tryEmit(Unit)
    }

    private suspend fun saveNow() {
        // Private tabs are never written to disk.
        val list = mutableTabs.value.filterNot { it.isPrivate }
        val selectedNormal = current()?.takeIf { !it.isPrivate }?.id ?: lastSelected[false]
        val snapshot = PersistedTabs(
            tabs = list.map { tab ->
                val state = tab.state.value
                PersistedTab(
                    url = state.url,
                    title = state.title,
                    pinned = state.pinned,
                    desktopMode = state.desktopMode,
                    sessionState = tab.sessionState?.toString(),
                )
            },
            selectedIndex = list.indexOfFirst { it.id == selectedNormal }.coerceAtLeast(0),
        )
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                try {
                    store.write(snapshot)
                } catch (e: IOException) {
                    messages.show("Couldn't save your open tabs: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun unreadableTabs(error: Exception): PersistedTabs? {
        val detail = error.message ?: error.javaClass.simpleName
        try {
            val copy = store.quarantine()
            messages.show("Your saved tabs couldn't be read ($detail). A copy was kept as ${copy.name}.")
        } catch (moveError: IOException) {
            messages.show("Your saved tabs couldn't be read ($detail).")
        }
        return null
    }

    // endregion

    // region Opening, selecting and closing

    fun newTab(
        url: String = Urls.BLANK,
        select: Boolean = true,
        opener: Tab? = null,
        private: Boolean = opener?.isPrivate ?: inPrivateMode(),
    ): Tab {
        val desktop = desktopMode.wantsDesktop(url)
        val tab = createTab(
            if (Urls.isBlank(url)) "" else url, "", pinned = false, desktop = desktop, openerId = opener?.id, private = private,
        )
        insert(tab, after = opener)
        tab.session.open(runtime)
        if (!Urls.isBlank(url)) tab.session.loadUri(url)
        if (select) select(tab) else setTabActive(tab, false)
        requestSave()
        return tab
    }

    /** A page asked for a new window (target="_blank", window.open). Gecko opens the returned session. */
    internal fun adoptWindowRequest(opener: Tab, uri: String): GeckoSession {
        val tab = createTab(
            uri, "", pinned = false, desktop = desktopMode.wantsDesktop(uri), openerId = opener.id, private = opener.isPrivate,
        )
        insert(tab, after = opener)
        select(tab)
        requestSave()
        return tab.session
    }

    /** An add-on called tabs.create(). Gecko opens the returned session and loads the add-on's URL. */
    fun adoptExtensionTab(active: Boolean, pinned: Boolean): GeckoSession {
        val opener = current()
        val tab = createTab(
            "", "", pinned = pinned, desktop = desktopMode.wantsDesktop(null), openerId = opener?.id,
            private = opener?.isPrivate == true,
        )
        insert(tab, after = opener)
        if (active) select(tab)
        requestSave()
        return tab.session
    }

    fun select(tab: Tab) {
        val previous = current()
        if (previous?.id == tab.id) return
        previous?.let { setTabActive(it, false) }
        selected.value = tab.id
        lastSelected[tab.isPrivate] = tab.id
        activate(tab)
        setTabActive(tab, true)
        requestSave()
    }

    /** Next or previous tab of the current kind (normal or private). */
    fun selectRelative(delta: Int) {
        val private = inPrivateMode()
        val list = mutableTabs.value.filter { it.isPrivate == private }
        if (list.size < 2) return
        val index = list.indexOfFirst { it.id == selected.value }.coerceAtLeast(0)
        select(list[(index + delta).mod(list.size)])
    }

    /** Closes a tab. Unless [recordForUndo] is false, it can be brought back with [reopenClosedTab]. */
    fun close(tab: Tab, recordForUndo: Boolean = true) {
        val list = mutableTabs.value
        val index = list.indexOfFirst { it.id == tab.id }
        if (index < 0) return
        val state = tab.state.value
        if (recordForUndo && (!Urls.isBlank(state.url) || tab.sessionState != null)) {
            closedTabs.addLast(
                ClosedTab(state.url, state.title, state.pinned, state.desktopMode, tab.sessionState, index, tab.isPrivate),
            )
            while (closedTabs.size > MAX_CLOSED_TABS) closedTabs.removeFirst()
            mutableClosedCount.value = closedTabs.size
        }
        val wasSelected = selected.value == tab.id
        val remaining = list.filterNot { it.id == tab.id }
        mutableTabs.value = remaining
        if (mutableContextMenu.value?.tab?.id == tab.id) mutableContextMenu.value = null
        if (tab.session.isOpen) tab.session.close()
        if (lastSelected[tab.isPrivate] == tab.id) lastSelected.remove(tab.isPrivate)
        if (wasSelected) selectAfterClosing(tab, remaining, index)
        if (tab.isPrivate && remaining.none { it.isPrivate }) endPrivateSession()
        requestSave()
    }

    /** Picks the tab to show after the selected one closes, staying in the same mode when possible. */
    private fun selectAfterClosing(closed: Tab, remaining: List<Tab>, index: Int) {
        val sameKind = remaining.filter { it.isPrivate == closed.isPrivate }
        val opener = sameKind.firstOrNull { it.id == closed.openerId }
        when {
            opener != null -> select(opener)
            sameKind.isNotEmpty() -> {
                // The neighbour at the closed tab's position, among tabs of the same kind.
                val before = remaining.take(index).count { it.isPrivate == closed.isPrivate }
                select(sameKind[before.coerceAtMost(sameKind.lastIndex)])
            }
            // The last private tab closed: back to the normal tabs.
            closed.isPrivate -> {
                val normal = remaining.filterNot { it.isPrivate }
                val previous = normal.firstOrNull { it.id == lastSelected[false] } ?: normal.lastOrNull()
                if (previous != null) select(previous) else newTab(private = false)
            }
            else -> newTab(private = false)
        }
    }

    /** Gecko discards private cookies, cache and storage once no private tab is left; forget their undo entries too. */
    private fun endPrivateSession() {
        closedTabs.removeAll { it.isPrivate }
        mutableClosedCount.value = closedTabs.size
    }

    /** Switches between normal and private tabs, opening a new tab when that mode has none. */
    fun switchMode(private: Boolean) {
        if (inPrivateMode() == private) return
        val candidates = mutableTabs.value.filter { it.isPrivate == private }
        val target = candidates.firstOrNull { it.id == lastSelected[private] } ?: candidates.lastOrNull()
        if (target != null) select(target) else newTab(private = private)
    }

    fun reopenClosedTab(): Tab? {
        val closed = closedTabs.removeLastOrNull() ?: return null
        mutableClosedCount.value = closedTabs.size
        val tab = createTab(closed.url, closed.title, closed.pinned, closed.desktopMode, openerId = null, private = closed.isPrivate)
        tab.sessionState = closed.sessionState
        tab.pendingRestore = true
        mutableTabs.update { list ->
            pinnedFirst(list.toMutableList().apply { add(closed.index.coerceIn(0, size), tab) })
        }
        select(tab)
        requestSave()
        return tab
    }

    fun setPinned(tab: Tab, pinned: Boolean) {
        tab.update { it.copy(pinned = pinned) }
        mutableTabs.update(::pinnedFirst)
        requestSave()
    }

    // endregion

    // region Navigation

    fun load(tab: Tab, url: String) {
        activate(tab)
        val desktop = desktopMode.wantsDesktop(url)
        if (DesktopModeManager.apply(tab.session, desktop)) tab.update { it.copy(desktopMode = desktop) }
        if (!tab.session.isOpen) tab.session.open(runtime)
        tab.update { it.copy(url = url, crashed = false) }
        tab.session.loadUri(url)
    }

    fun reload(tab: Tab, bypassCache: Boolean = false) {
        if (tab.state.value.crashed || !tab.session.isOpen) {
            recover(tab)
            return
        }
        tab.session.reload(if (bypassCache) GeckoSession.LOAD_FLAGS_BYPASS_CACHE else GeckoSession.LOAD_FLAGS_NONE)
    }

    /** Switches the page between desktop and mobile layout and remembers the choice for its site. */
    fun setDesktopMode(tab: Tab, desktop: Boolean) {
        val url = tab.state.value.url
        if (Urls.isWeb(url)) desktopMode.setForSite(url, desktop)
        if (DesktopModeManager.apply(tab.session, desktop)) {
            tab.update { it.copy(desktopMode = desktop) }
            if (!Urls.isBlank(url)) tab.session.reload()
        }
        requestSave()
    }

    /** Brings back a tab whose content process crashed or was killed by Android to free memory. */
    fun recover(tab: Tab) {
        tab.update { it.copy(crashed = false) }
        if (!tab.session.isOpen) tab.session.open(runtime)
        val state = tab.sessionState
        val url = tab.state.value.url
        when {
            state != null -> tab.session.restoreState(state)
            !Urls.isBlank(url) -> tab.session.loadUri(url)
        }
        if (selected.value == tab.id) setTabActive(tab, true)
    }

    /** Saves a link or image from the context menu, using the browser's cookies for the site. */
    fun downloadUrl(url: String) {
        scope.launch {
            val response = try {
                executor.fetch(WebRequest(url)).await()
            } catch (e: WebRequestError) {
                messages.show("Download failed (network error ${e.code}).")
                return@launch
            } catch (e: IllegalArgumentException) {
                messages.show("That link can't be downloaded.")
                return@launch
            }
            when {
                response == null -> messages.show("Download failed: no response from the server.")
                response.statusCode !in 200..299 -> messages.show("Download failed: the server answered ${response.statusCode}.")
                else -> downloads.enqueue(response)
            }
        }
    }

    fun dismissContextMenu() {
        mutableContextMenu.value = null
    }

    // endregion

    // region Callbacks from TabDelegates

    internal fun onTitleChange(tab: Tab, title: String) {
        if (!tab.isPrivate) history.updateTitle(tab.state.value.url, title)
    }

    internal fun showContextMenu(request: ContextMenuRequest) {
        mutableContextMenu.value = request
    }

    internal fun onExternalResponse(response: org.mozilla.geckoview.WebResponse) = downloads.enqueue(response)

    internal fun onPageLoaded(tab: Tab) {
        val url = tab.state.value.url
        if (!Urls.isWeb(url)) {
            tab.favicon.value = null
            return
        }
        scope.launch { tab.favicon.value = favicons.load(url) }
    }

    internal fun handleLoadRequest(
        tab: Tab,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny> {
        val uri = request.uri
        val scheme = Uri.parse(uri).scheme?.lowercase()
        if (scheme == null || scheme in GECKO_SCHEMES) {
            val isWeb = scheme == "http" || scheme == "https"
            if (isWeb && request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                val desktop = desktopMode.wantsDesktop(uri)
                if (DesktopModeManager.apply(tab.session, desktop)) {
                    tab.update { it.copy(desktopMode = desktop) }
                    // Start the load again so its very first request already has the right user agent.
                    mainHandler.post { tab.session.loadUri(uri) }
                    return GeckoResult.deny()
                }
            }
            return GeckoResult.allow()
        }
        openExternally(tab, uri, scheme, request.hasUserGesture)
        return GeckoResult.deny()
    }

    private fun openExternally(tab: Tab, uri: String, scheme: String, userInitiated: Boolean) {
        val launch = {
            when (val result = ExternalLinks.open(context, uri)) {
                ExternalLinks.Result.Opened -> Unit
                is ExternalLinks.Result.Fallback -> load(tab, result.url)
                is ExternalLinks.Result.NoApp -> messages.show(result.reason)
            }
        }
        if (userInitiated) {
            launch()
        } else {
            messages.show(UserMessage("This page tried to open another app ($scheme: link).", "Open", launch))
        }
    }

    // endregion

    private fun createTab(
        url: String,
        title: String,
        pinned: Boolean,
        desktop: Boolean,
        openerId: Long?,
        private: Boolean,
    ): Tab {
        val session = GeckoSession(DesktopModeManager.sessionSettings(desktop, private))
        val tab = Tab(
            id = nextId++,
            session = session,
            initialState = TabState(url = url, title = title, pinned = pinned, desktopMode = desktop),
            openerId = openerId,
            isPrivate = private,
        )
        val delegates = TabDelegates(tab, this)
        session.setNavigationDelegate(delegates)
        session.setProgressDelegate(delegates)
        session.setContentDelegate(delegates)
        session.setPromptDelegate(promptDelegate)
        session.setPermissionDelegate(permissionDelegate)
        if (!private) session.setHistoryDelegate(historyDelegate)
        sessionListeners.forEach { it(session) }
        return tab
    }

    private fun insert(tab: Tab, after: Tab?) {
        mutableTabs.update { list ->
            val openerIndex = after?.let { opener -> list.indexOfFirst { it.id == opener.id } } ?: -1
            val index = if (openerIndex >= 0) {
                // After the opener and the tabs it already opened, like desktop browsers.
                openerIndex + 1 + list.drop(openerIndex + 1).takeWhile { it.openerId == after?.id }.size
            } else {
                list.size
            }
            pinnedFirst(list.toMutableList().apply { add(index, tab) })
        }
    }

    private fun activate(tab: Tab) {
        if (!tab.pendingRestore) return
        tab.pendingRestore = false
        tab.session.open(runtime)
        val state = tab.sessionState
        val url = tab.state.value.url
        when {
            state != null -> tab.session.restoreState(state)
            !Urls.isBlank(url) -> tab.session.loadUri(url)
        }
    }

    private fun setTabActive(tab: Tab, active: Boolean) {
        if (!tab.session.isOpen) return
        tab.session.setActive(active)
        runtime.webExtensionController.setTabActive(tab.session, active)
    }

    private fun pinnedFirst(list: List<Tab>): List<Tab> =
        list.filter { it.state.value.pinned } + list.filterNot { it.state.value.pinned }

    private companion object {
        const val SAVE_DELAY_MS = 500L
        const val MAX_CLOSED_TABS = 25
        val GECKO_SCHEMES = setOf(
            "http", "https", "about", "data", "blob", "javascript", "file",
            "moz-extension", "resource", "view-source", "chrome", "jar", "moz-icon",
        )
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.tabs

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import org.mozilla.geckoview.GeckoSession

enum class Security { NONE, SECURE, INSECURE }

data class TabState(
    val url: String = "",
    val title: String = "",
    val progress: Int = 100,
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val security: Security = Security.NONE,
    val desktopMode: Boolean = false,
    val pinned: Boolean = false,
    val fullscreen: Boolean = false,
    /** The content process crashed or was killed by Android to free memory. */
    val crashed: Boolean = false,
    /** The page looks like an article that reader view can show. */
    val readerable: Boolean = false,
)

class Tab internal constructor(
    val id: Long,
    val session: GeckoSession,
    initialState: TabState,
    /** The tab that opened this one, selected again if this tab is closed right away. */
    val openerId: Long?,
    /** Private tabs keep no history and are never saved; Gecko forgets their data when the last one closes. */
    val isPrivate: Boolean,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<TabState> = mutableState.asStateFlow()

    /** Small screenshot for the tab switcher, taken when leaving the tab. */
    val thumbnail = MutableStateFlow<Bitmap?>(null)

    val favicon = MutableStateFlow<Bitmap?>(null)

    /** Latest back/forward history and scroll position, saved so tabs survive restarts. */
    internal var sessionState: GeckoSession.SessionState? = null

    /** Restored from disk but not opened yet: the session opens the first time the tab is shown. */
    internal var pendingRestore: Boolean = false

    internal fun update(transform: (TabState) -> TabState) = mutableState.update(transform)
}

@Serializable
internal data class PersistedTab(
    val url: String,
    val title: String,
    val pinned: Boolean = false,
    val desktopMode: Boolean = false,
    val sessionState: String? = null,
)

@Serializable
internal data class PersistedTabs(
    val tabs: List<PersistedTab> = emptyList(),
    val selectedIndex: Int = 0,
)

internal data class ClosedTab(
    val url: String,
    val title: String,
    val pinned: Boolean,
    val desktopMode: Boolean,
    val sessionState: GeckoSession.SessionState?,
    val index: Int,
    val isPrivate: Boolean,
)

/** A long-press on a link, image or media element in a page. */
data class ContextMenuRequest(
    val tab: Tab,
    val linkUrl: String?,
    val linkText: String?,
    val mediaUrl: String?,
    val isImage: Boolean,
)

// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.tabs

import io.github.cng605568art.browser.desktop.DesktopModeManager
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

/** Feeds one tab's GeckoSession events into its [TabState] and back into the [TabRepository]. */
internal class TabDelegates(
    private val tab: Tab,
    private val repository: TabRepository,
) : GeckoSession.NavigationDelegate, GeckoSession.ProgressDelegate, GeckoSession.ContentDelegate {

    // region NavigationDelegate

    override fun onLocationChange(
        session: GeckoSession,
        url: String?,
        perms: List<ContentPermission>,
        hasUserGesture: Boolean,
    ) {
        val location = url.orEmpty()
        tab.update {
            it.copy(
                url = if (location == "about:blank") "" else location,
                desktopMode = DesktopModeManager.isDesktop(session),
            )
        }
        repository.requestSave()
    }

    override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
        tab.update { it.copy(canGoBack = canGoBack) }
    }

    override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
        tab.update { it.copy(canGoForward = canGoForward) }
    }

    override fun onLoadRequest(
        session: GeckoSession,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny>? = repository.handleLoadRequest(tab, request)

    override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? =
        GeckoResult.fromValue(repository.adoptWindowRequest(tab, uri))

    override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? =
        GeckoResult.fromValue(ErrorPages.create(uri, error))

    // endregion

    // region ProgressDelegate

    override fun onPageStart(session: GeckoSession, url: String) {
        tab.update { it.copy(loading = true, progress = INITIAL_PROGRESS, crashed = false) }
    }

    override fun onPageStop(session: GeckoSession, success: Boolean) {
        tab.update { it.copy(loading = false, progress = 100) }
        repository.onPageLoaded(tab)
    }

    override fun onProgressChange(session: GeckoSession, progress: Int) {
        tab.update { it.copy(progress = progress.coerceAtLeast(INITIAL_PROGRESS)) }
    }

    override fun onSecurityChange(
        session: GeckoSession,
        securityInfo: GeckoSession.ProgressDelegate.SecurityInformation,
    ) {
        val url = tab.state.value.url
        val security = when {
            securityInfo.isSecure -> Security.SECURE
            url.startsWith("http://") -> Security.INSECURE
            else -> Security.NONE
        }
        tab.update { it.copy(security = security) }
    }

    override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
        tab.sessionState = sessionState
        repository.requestSave()
    }

    // endregion

    // region ContentDelegate

    override fun onTitleChange(session: GeckoSession, title: String?) {
        tab.update { it.copy(title = title.orEmpty()) }
        repository.onTitleChange(tab, title.orEmpty())
        repository.requestSave()
    }

    override fun onFocusRequest(session: GeckoSession) {
        repository.select(tab)
    }

    override fun onCloseRequest(session: GeckoSession) {
        repository.close(tab, recordForUndo = false)
    }

    override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
        tab.update { it.copy(fullscreen = fullScreen) }
    }

    override fun onContextMenu(session: GeckoSession, screenX: Int, screenY: Int, element: ContextElement) {
        val media = element.srcUri?.takeIf {
            element.type == ContextElement.TYPE_IMAGE || element.type == ContextElement.TYPE_VIDEO ||
                element.type == ContextElement.TYPE_AUDIO
        }
        if (element.linkUri == null && media == null) return
        repository.showContextMenu(
            ContextMenuRequest(
                tab = tab,
                linkUrl = element.linkUri,
                linkText = element.linkText ?: element.title,
                mediaUrl = media,
                isImage = element.type == ContextElement.TYPE_IMAGE,
            ),
        )
    }

    override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
        repository.onExternalResponse(response)
    }

    override fun onCrash(session: GeckoSession) {
        tab.update { it.copy(crashed = true, loading = false, fullscreen = false) }
    }

    override fun onKill(session: GeckoSession) {
        tab.update { it.copy(crashed = true, loading = false, fullscreen = false) }
    }

    // endregion

    private companion object {
        const val INITIAL_PROGRESS = 5
    }
}

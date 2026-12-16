// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.core.UserMessage
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.extensions.ExtensionPopupHost
import io.github.cng605568art.browser.history.HistoryEntry
import io.github.cng605568art.browser.reader.ReaderMode
import io.github.cng605568art.browser.tabs.TabState
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.screens.AddonsScreen
import io.github.cng605568art.browser.ui.screens.BookmarksScreen
import io.github.cng605568art.browser.ui.screens.HistoryScreen
import io.github.cng605568art.browser.ui.screens.PasswordsScreen
import io.github.cng605568art.browser.ui.screens.SitePermissionsScreen
import io.github.cng605568art.browser.ui.screens.SettingsScreen
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import org.mozilla.geckoview.BasicSelectionActionDelegate

/**
 * The browser window. Phones (compact width) get the page with a bottom toolbar; tablets,
 * foldables, Samsung DeX and desktop windows get a tab strip and a top toolbar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(
    container: AppContainer,
    ui: BrowserUiController,
    widthSizeClass: WindowWidthSizeClass,
    onFullscreenChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val wide = widthSizeClass != WindowWidthSizeClass.Compact
    val tabs by container.tabs.tabs.collectAsStateWithLifecycle()
    val selected by container.tabs.selectedTab.collectAsStateWithLifecycle()
    val selectedId by container.tabs.selectedId.collectAsStateWithLifecycle()
    val closedCount by container.tabs.closedCount.collectAsStateWithLifecycle()
    val contextMenu by container.tabs.contextMenu.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarks.bookmarks.collectAsStateWithLifecycle()
    val engine by container.searchEngines.current.collectAsStateWithLifecycle()
    val actions by container.extensions.actions.collectAsStateWithLifecycle()
    val popup by container.extensions.popup.collectAsStateWithLifecycle()
    val readerBase by container.reader.baseUrl.collectAsStateWithLifecycle()
    val tabState: TabState? = selected?.let { tab -> tab.state.collectAsStateWithLifecycle().value }
    val currentTab = selected
    val private = currentTab?.isPrivate == true
    val modeTabs = tabs.filter { it.isPrivate == private }

    // Android's floating Copy / Select all / Paste toolbar for text selected in pages.
    val activity = LocalActivity.current
    LaunchedEffect(currentTab, activity) {
        val session = currentTab?.session ?: return@LaunchedEffect
        if (activity != null && session.selectionActionDelegate == null) {
            session.setSelectionActionDelegate(BasicSelectionActionDelegate(activity))
        }
    }

    val fullscreen = tabState?.fullscreen == true
    LaunchedEffect(fullscreen) { onFullscreenChange(fullscreen) }

    val query = rememberTextFieldState()
    val editing = ui.addressEditing
    fun startEditing() {
        // Start with the current address selected, so typing replaces it.
        query.setTextAndSelectAll(container.tabs.current()?.let(ui::pageUrl).orEmpty())
        ui.addressEditing = true
    }
    LaunchedEffect(ui) { ui.addressFocusRequests.collect { startEditing() } }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(container.messages) {
        container.messages.messages.collect { message ->
            val result = snackbar.showSnackbar(
                message = message.text,
                actionLabel = message.actionLabel,
                duration = if (message.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) message.onAction?.invoke()
        }
    }

    val url = tabState?.url.orEmpty()
    // In reader view, the article's own address stands in for the reader page's.
    val articleUrl = ReaderMode.originalUrl(url, readerBase)
    val pageUrl = articleUrl ?: url
    val reader = if (articleUrl != null || tabState?.readerable == true) {
        ReaderButton(active = articleUrl != null, onClick = ui::toggleReader)
    } else {
        null
    }
    val bookmarked = Urls.isWeb(pageUrl) && bookmarks.any { it.url == pageUrl }

    // Find in page belongs to one page: close it when the tab or its address changes.
    LaunchedEffect(currentTab?.id, url) { ui.closeFind() }

    val queryText = query.text.toString()
    val historySuggestions by produceState(emptyList<HistoryEntry>(), queryText, editing) {
        value = if (editing && queryText.isNotBlank()) container.history.suggest(queryText, MAX_HISTORY_SUGGESTIONS) else emptyList()
    }

    val menuEntries = buildList {
        add(MenuEntry("New tab", BrowserIcons.Add, { ui.newTab(private = false) }))
        add(MenuEntry("New private tab", BrowserIcons.Private, { ui.newTab(private = true) }))
        add(MenuEntry("Reopen closed tab", BrowserIcons.Restore, ui::reopenClosedTab, enabled = closedCount > 0))
        if (!wide) {
            add(MenuEntry("Forward", BrowserIcons.Forward, { currentTab?.session?.goForward() }, enabled = tabState?.canGoForward == true))
            add(
                MenuEntry(
                    if (bookmarked) "Remove bookmark" else "Bookmark this page",
                    if (bookmarked) BrowserIcons.StarFilled else BrowserIcons.Star,
                    { currentTab?.let(ui::toggleBookmark) },
                    enabled = Urls.isWeb(pageUrl),
                ),
            )
        }
        add(MenuEntry("Find in page", BrowserIcons.Search, ui::openFind, enabled = !Urls.isBlank(url)))
        if (reader != null) {
            add(MenuEntry("Reader view", BrowserIcons.Reader, ui::toggleReader, checked = reader.active))
        }
        add(
            MenuEntry(
                "Desktop site",
                BrowserIcons.Desktop,
                { currentTab?.let { container.tabs.setDesktopMode(it, tabState?.desktopMode != true) } },
                checked = tabState?.desktopMode == true,
            ),
        )
        add(MenuEntry("Share page", BrowserIcons.Share, { share(context, pageUrl, container.messages) }, enabled = Urls.isWeb(pageUrl)))
        add(MenuEntry("History", BrowserIcons.History, { ui.openScreen(Screen.HISTORY) }))
        add(MenuEntry("Bookmarks", BrowserIcons.Bookmarks, { ui.openScreen(Screen.BOOKMARKS) }))
        add(MenuEntry("Add-ons", BrowserIcons.Extensions, { ui.openScreen(Screen.ADDONS) }))
        add(MenuEntry("Settings", BrowserIcons.Settings, { ui.openScreen(Screen.SETTINGS) }))
    }
    val reloadOrStop = {
        currentTab?.let { tab -> if (tabState?.loading == true) tab.session.stop() else container.tabs.reload(tab) }
        Unit
    }
    val colors = MaterialTheme.colorScheme
    val imeVisible = WindowInsets.isImeVisible

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .imePadding(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .then(
                    if (fullscreen) {
                        Modifier
                    } else {
                        Modifier
                            .statusBarsPadding()
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    },
                ),
        ) {
            if (wide && !fullscreen) {
                TabStrip(
                    tabs = modeTabs,
                    selectedId = selectedId,
                    private = private,
                    onSelect = ui::selectTab,
                    onClose = ui::closeTab,
                    onTogglePin = { tab -> container.tabs.setPinned(tab, !tab.state.value.pinned) },
                    onNewTab = { ui.newTab() },
                    onTogglePrivate = { ui.setPrivateMode(!private) },
                )
                DesktopToolbar(
                    state = tabState,
                    pageUrl = pageUrl,
                    private = private,
                    articleUrl = articleUrl,
                    reader = reader,
                    bookmarked = bookmarked,
                    actions = actions,
                    menuEntries = menuEntries,
                    menuOpen = ui.menuOpen,
                    onMenuOpenChange = { ui.menuOpen = it },
                    editing = editing,
                    query = query,
                    onStartEditing = ::startEditing,
                    onStopEditing = { ui.addressEditing = false },
                    onSubmit = ui::navigate,
                    onBack = { currentTab?.session?.goBack() },
                    onForward = { currentTab?.session?.goForward() },
                    onReloadOrStop = reloadOrStop,
                    onToggleBookmark = { currentTab?.let(ui::toggleBookmark) },
                    onAction = container.extensions::clickAction,
                )
                ProgressLine(tabState)
                Hairline()
                if (ui.findOpen) {
                    FindBar(
                        status = ui.findStatus,
                        focusRequests = ui.findFocusRequests,
                        onQueryChange = ui::find,
                        onNext = { ui.findAgain(backwards = false) },
                        onPrevious = { ui.findAgain(backwards = true) },
                        onClose = ui::closeFind,
                    )
                    Hairline()
                }
            }
            if (!fullscreen && url.startsWith("about:config")) AboutConfigWarning()

            Box(Modifier.weight(1f).fillMaxWidth()) {
                GeckoViewHost(
                    session = currentTab?.session,
                    background = colors.background,
                    onViewChanged = { ui.geckoView = it },
                    modifier = Modifier.fillMaxSize(),
                )
                if (tabState != null && Urls.isBlank(tabState.url) && !tabState.loading) {
                    NewTabPage(bookmarks, container.favicons, private = private, onOpen = ui::load)
                }
                if (tabState?.crashed == true) {
                    CrashedTabNotice(onReload = { currentTab?.let(container.tabs::recover) })
                }
                if (editing) {
                    SuggestionsPanel(
                        query = queryText,
                        engine = engine,
                        bookmarks = bookmarks,
                        history = historySuggestions,
                        onOpen = ui::load,
                        modifier = Modifier
                            .align(if (wide) Alignment.TopCenter else Alignment.BottomCenter)
                            .widthIn(max = 760.dp)
                            .fillMaxWidth(),
                    )
                }
            }

            if (!wide && !fullscreen && ui.findOpen) {
                Hairline()
                FindBar(
                    status = ui.findStatus,
                    focusRequests = ui.findFocusRequests,
                    onQueryChange = ui::find,
                    onNext = { ui.findAgain(backwards = false) },
                    onPrevious = { ui.findAgain(backwards = true) },
                    onClose = ui::closeFind,
                    modifier = Modifier.navigationBarsPadding(),
                )
            } else if (!wide && !fullscreen && (!imeVisible || editing)) {
                ProgressLine(tabState)
                Hairline()
                PhoneBottomBar(
                    state = tabState,
                    tabCount = modeTabs.size,
                    private = private,
                    articleUrl = articleUrl,
                    reader = reader,
                    editing = editing,
                    query = query,
                    onStartEditing = ::startEditing,
                    onStopEditing = { ui.addressEditing = false },
                    onSubmit = ui::navigate,
                    onReloadOrStop = reloadOrStop,
                    onSwitchTab = ui::switchTab,
                    onOpenTabs = ui::openTabSwitcher,
                    onOpenMenu = { ui.menuOpen = true },
                    modifier = Modifier.navigationBarsPadding(),
                )
            } else if (!fullscreen) {
                Spacer(Modifier.navigationBarsPadding())
            }
        }

        if (!wide) {
            AnimatedVisibility(
                visible = ui.tabSwitcherOpen,
                enter = fadeIn(tween(120)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 4 },
                exit = fadeOut(tween(120)) + slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 4 },
            ) {
                TabSwitcher(
                    allTabs = tabs,
                    selectedId = selectedId,
                    closedCount = closedCount,
                    startPrivate = private,
                    onSelect = ui::selectTab,
                    onClose = ui::closeTab,
                    onNewTab = { newPrivate -> ui.newTab(private = newPrivate) },
                    onReopenClosed = ui::reopenClosedTab,
                    onDismiss = ui::closeTabSwitcher,
                )
            }
        }

        AnimatedContent(
            targetState = ui.screen,
            transitionSpec = {
                (fadeIn(tween(150)) + slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it / 6 })
                    .togetherWith(fadeOut(tween(120)) + slideOutHorizontally(spring(stiffness = Spring.StiffnessMedium)) { it / 6 })
            },
            label = "screen",
        ) { target ->
            when (target) {
                Screen.BROWSER -> Unit
                Screen.SETTINGS -> SettingsScreen(container, ui)
                Screen.ADDONS -> AddonsScreen(container, ui)
                Screen.BOOKMARKS -> BookmarksScreen(container, ui)
                Screen.HISTORY -> HistoryScreen(container, ui)
                Screen.PASSWORDS -> PasswordsScreen(container, ui)
                Screen.SITE_PERMISSIONS -> SitePermissionsScreen(container, ui)
            }
        }

        ExtensionPopupHost(
            popup = popup,
            wide = wide,
            topOffset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + WIDE_CHROME_HEIGHT,
            onDismiss = container.extensions::closePopup,
        )

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (!wide && !fullscreen) 60.dp else 8.dp),
        )
    }

    if (!wide && ui.menuOpen) {
        PhoneMenuSheet(
            entries = menuEntries,
            actions = actions,
            onAction = container.extensions::clickAction,
            onDismiss = { ui.menuOpen = false },
        )
    }

    contextMenu?.let { request ->
        ContextMenuSheet(
            request = request,
            onDismiss = container.tabs::dismissContextMenu,
            onOpenInNewTab = { link, background ->
                val tab = container.tabs.newTab(link, select = !background, opener = request.tab)
                if (background) {
                    container.messages.show(UserMessage("Opened in background", "Switch") { ui.selectTab(tab) })
                }
            },
            onCopy = { text -> copy(context, text, container.messages) },
            onShare = { text -> share(context, text, container.messages) },
            onDownload = container.tabs::downloadUrl,
        )
    }

    PromptHost(container.prompts, container.permissions, container.messages)
    PermissionRequestHost(container.permissions)

    val openerStillOpen = currentTab?.openerId?.let { id -> tabs.any { it.id == id } } == true
    val backEnabled = popup != null || ui.screen != Screen.BROWSER || ui.tabSwitcherOpen || editing || ui.findOpen ||
        fullscreen || tabState?.canGoBack == true || openerStillOpen
    BackHandler(enabled = backEnabled) {
        when {
            popup != null -> container.extensions.closePopup()
            ui.screen != Screen.BROWSER -> ui.closeScreen()
            ui.tabSwitcherOpen -> ui.closeTabSwitcher()
            editing -> ui.addressEditing = false
            ui.findOpen -> ui.closeFind()
            fullscreen -> currentTab?.session?.exitFullScreen()
            tabState?.canGoBack == true -> currentTab?.session?.goBack()
            // A tab opened from a link goes away on back, returning to the page that opened it.
            else -> currentTab?.let { container.tabs.close(it) }
        }
    }
}

/** 2 dp loading bar; the space is always reserved so the layout never jumps. */
@Composable
private fun ProgressLine(state: TabState?) {
    val loading = state?.loading == true
    val progress by animateFloatAsState(
        targetValue = if (loading) state.progress / 100f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "progress",
    )
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        if (loading) {
            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun AboutConfigWarning() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BrowserIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            "Power-user settings. Changing them can break websites, weaken security or stop the browser from starting.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun CrashedTabNotice(onReload: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("This tab stopped", style = MaterialTheme.typography.titleMedium)
            Text(
                "The page crashed, or Android closed it to free memory.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onReload, shape = MaterialTheme.shapes.small) { Text("Reload tab") }
        }
    }
}

private fun share(context: Context, text: String, messages: UserMessages) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (e: ActivityNotFoundException) {
        messages.show("No app is available to share with.")
    }
}

private fun copy(context: Context, text: String, messages: UserMessages) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("Link", text))
    // Android 13+ shows its own confirmation when something is copied.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) messages.show("Copied")
}

/** Status bar inset is added separately; this is the tab strip plus the toolbar. */
private val WIDE_CHROME_HEIGHT = 92.dp

private const val MAX_HISTORY_SUGGESTIONS = 6

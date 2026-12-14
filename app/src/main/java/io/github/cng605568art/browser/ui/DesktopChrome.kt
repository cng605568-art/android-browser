// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.extensions.ExtensionAction
import io.github.cng605568art.browser.tabs.Tab
import io.github.cng605568art.browser.tabs.TabState
import io.github.cng605568art.browser.ui.components.SiteIcon
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import androidx.compose.material3.DropdownMenuItem

/** PC-style tab strip for tablets, foldables, Samsung DeX and desktop windows. */
@Composable
fun TabStrip(
    tabs: List<Tab>,
    selectedId: Long?,
    onSelect: (Tab) -> Unit,
    onClose: (Tab) -> Unit,
    onTogglePin: (Tab) -> Unit,
    onNewTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val selectedIndex = tabs.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedIndex, tabs.size) {
        if (selectedIndex >= 0) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val fullyVisible = visible.any { it.index == selectedIndex && it.offset >= 0 }
            if (!fullyVisible) listState.animateScrollToItem(selectedIndex)
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        val pinnedCount = tabs.count { it.state.value.pinned }
        val unpinnedCount = (tabs.size - pinnedCount).coerceAtLeast(1)
        val available = maxWidth - NEW_TAB_BUTTON_WIDTH - PINNED_TAB_WIDTH * pinnedCount
        val tabWidth = (available / unpinnedCount).coerceIn(MIN_TAB_WIDTH, MAX_TAB_WIDTH)
        Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.Bottom) {
            LazyRow(state = listState, modifier = Modifier.weight(1f, fill = false).fillMaxHeight()) {
                items(tabs, key = { it.id }) { tab ->
                    TabChip(
                        tab = tab,
                        selected = tab.id == selectedId,
                        width = tabWidth,
                        onSelect = { onSelect(tab) },
                        onClose = { onClose(tab) },
                        onTogglePin = { onTogglePin(tab) },
                    )
                }
            }
            Box(Modifier.width(NEW_TAB_BUTTON_WIDTH).fillMaxHeight(), contentAlignment = Alignment.Center) {
                ToolbarButton(BrowserIcons.Add, "New tab", onNewTab)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabChip(
    tab: Tab,
    selected: Boolean,
    width: androidx.compose.ui.unit.Dp,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val state by tab.state.collectAsStateWithLifecycle()
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    val title = tabTitle(state)

    Box(
        modifier = Modifier
            .width(if (state.pinned) PINNED_TAB_WIDTH else width)
            .fillMaxHeight()
            .padding(top = 4.dp, end = 1.dp)
            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
            .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
            .pointerInput(tab.id) {
                // Middle click closes the tab, as on desktop browsers.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isTertiaryPressed) {
                            event.changes.forEach { it.consume() }
                            onClose()
                        }
                    }
                }
            }
            .combinedClickable(onClick = onSelect, onLongClick = { menuOpen = true }),
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(start = if (state.pinned) 0.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = if (state.pinned) Modifier.fillMaxWidth() else Modifier,
                contentAlignment = Alignment.Center,
            ) {
                if (state.loading) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.5.dp)
                } else {
                    SiteIcon(favicon, state.url, title, size = 16.dp)
                }
            }
            if (!state.pinned) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected || width >= SHOW_CLOSE_WIDTH) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(28.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .combinedClickable(onClick = onClose, onClickLabel = "Close tab"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(BrowserIcons.Close, contentDescription = "Close ${title}", modifier = Modifier.size(14.dp))
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(if (state.pinned) "Unpin tab" else "Pin tab") },
                leadingIcon = { Icon(BrowserIcons.Pin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    menuOpen = false
                    onTogglePin()
                },
            )
            DropdownMenuItem(
                text = { Text("Close tab") },
                leadingIcon = { Icon(BrowserIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    menuOpen = false
                    onClose()
                },
            )
        }
    }
}

/** Back, forward, reload, the address field, bookmark star, add-on buttons and the menu. */
@Composable
fun DesktopToolbar(
    state: TabState?,
    bookmarked: Boolean,
    actions: List<ExtensionAction>,
    menuEntries: List<MenuEntry>,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    editing: Boolean,
    query: TextFieldState,
    onStartEditing: () -> Unit,
    onStopEditing: () -> Unit,
    onSubmit: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    onAction: (ExtensionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolbarButton(BrowserIcons.Back, "Back", onBack, enabled = state?.canGoBack == true)
        ToolbarButton(BrowserIcons.Forward, "Forward", onForward, enabled = state?.canGoForward == true)
        val loading = state?.loading == true
        ToolbarButton(
            icon = if (loading) BrowserIcons.Close else BrowserIcons.Reload,
            contentDescription = if (loading) "Stop loading" else "Reload",
            onClick = onReloadOrStop,
        )
        AddressField(
            state = state,
            editing = editing,
            query = query,
            onStartEditing = onStartEditing,
            onStopEditing = onStopEditing,
            onSubmit = onSubmit,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            trailing = if (Urls.isWeb(state?.url)) {
                {
                    ToolbarButton(
                        icon = if (bookmarked) BrowserIcons.StarFilled else BrowserIcons.Star,
                        contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark this page",
                        onClick = onToggleBookmark,
                        tint = if (bookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                null
            },
        )
        actions.forEach { action -> ExtensionActionButton(action) { onAction(action) } }
        Box {
            ToolbarButton(BrowserIcons.More, "Menu", { onMenuOpenChange(true) })
            DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpenChange(false) }) {
                DesktopMenuItems(menuEntries) { onMenuOpenChange(false) }
            }
        }
    }
}

fun tabTitle(state: TabState): String = when {
    state.title.isNotBlank() -> state.title
    Urls.isBlank(state.url) -> "New tab"
    else -> Urls.display(state.url)
}

private val NEW_TAB_BUTTON_WIDTH = 48.dp
private val PINNED_TAB_WIDTH = 44.dp
private val MIN_TAB_WIDTH = 96.dp
private val MAX_TAB_WIDTH = 220.dp
private val SHOW_CLOSE_WIDTH = 130.dp

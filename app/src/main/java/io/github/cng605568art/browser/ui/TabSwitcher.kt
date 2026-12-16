// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.tabs.Tab
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.SiteIcon
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.grid.items as gridItems

/**
 * Full-screen tab overview for phones: grid or list, swipe a tab sideways to close it. Normal
 * and private tabs are shown in two sections.
 */
@Composable
fun TabSwitcher(
    allTabs: List<Tab>,
    selectedId: Long?,
    closedCount: Int,
    startPrivate: Boolean,
    onSelect: (Tab) -> Unit,
    onClose: (Tab) -> Unit,
    onNewTab: (private: Boolean) -> Unit,
    onReopenClosed: () -> Unit,
    onDismiss: () -> Unit,
) {
    var grid by rememberSaveable { mutableStateOf(true) }
    var showPrivate by rememberSaveable { mutableStateOf(startPrivate) }
    val tabs = allTabs.filter { it.isPrivate == showPrivate }
    val privateCount = allTabs.count { it.isPrivate }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f)) {
                SectionTab("Tabs ${allTabs.size - privateCount}", selected = !showPrivate, onClick = { showPrivate = false })
                SectionTab("Private $privateCount", selected = showPrivate, onClick = { showPrivate = true })
            }
            if (closedCount > 0) ToolbarButton(BrowserIcons.Restore, "Reopen closed tab", onReopenClosed)
            ToolbarButton(
                if (grid) BrowserIcons.ListView else BrowserIcons.GridView,
                if (grid) "Show as list" else "Show as grid",
                { grid = !grid },
            )
            ToolbarButton(BrowserIcons.Close, "Close tab overview", onDismiss)
        }
        Hairline()
        Box(Modifier.weight(1f)) {
            if (tabs.isEmpty() && showPrivate) {
                Text(
                    "Private tabs don't save history, and Kestrel forgets their cookies, cache and site data " +
                        "when you close the last one. Downloads and bookmarks you make are kept.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else if (grid) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    gridItems(tabs, key = { it.id }) { tab ->
                        SwipeToClose(onClose = { onClose(tab) }) {
                            TabCard(tab, tab.id == selectedId, onSelect = { onSelect(tab) }, onClose = { onClose(tab) })
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(tabs, key = { it.id }) { tab ->
                        SwipeToClose(onClose = { onClose(tab) }) {
                            TabListRow(tab, tab.id == selectedId, onSelect = { onSelect(tab) }, onClose = { onClose(tab) })
                        }
                    }
                }
            }
        }
        Hairline()
        Button(
            onClick = { onNewTab(showPrivate) },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().padding(12.dp).height(48.dp),
        ) {
            Icon(if (showPrivate) BrowserIcons.Private else BrowserIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (showPrivate) "New private tab" else "New tab")
        }
    }
}

/** One of the two section headers (normal, private): text with a 2 dp underline when selected. */
@Composable
private fun SectionTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .height(56.dp)
            .width(IntrinsicSize.Max)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .height(2.dp)
                .fillMaxWidth()
                .background(if (selected) colors.primary else androidx.compose.ui.graphics.Color.Transparent),
        )
    }
}

/** Lets a tab be flicked away sideways; it springs back if the swipe is too short. */
@Composable
private fun SwipeToClose(onClose: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    Box(
        Modifier
            .graphicsLayer {
                translationX = offset.value
                alpha = 1f - (abs(offset.value) / (size.width.coerceAtLeast(1f))).coerceIn(0f, 0.8f)
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (abs(offset.value) > size.width * DISMISS_FRACTION) {
                                offset.animateTo(sign(offset.value) * size.width * 1.1f, spring(stiffness = Spring.StiffnessMedium))
                                onClose()
                            } else {
                                offset.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f, spring()) } },
                ) { change, amount ->
                    change.consume()
                    scope.launch { offset.snapTo(offset.value + amount) }
                }
            },
    ) { content() }
}

@Composable
private fun TabCard(tab: Tab, selected: Boolean, onSelect: () -> Unit, onClose: () -> Unit) {
    val state by tab.state.collectAsStateWithLifecycle()
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    val thumbnail by tab.thumbnail.collectAsStateWithLifecycle()
    val title = tabTitle(state)
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, MaterialTheme.shapes.medium)
            .background(colors.surfaceContainerLow)
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(36.dp).padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SiteIcon(favicon, state.url, title, size = 14.dp)
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            CloseTabButton(title, onClose)
        }
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.78f).background(colors.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            val image = thumbnail
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = Urls.siteKey(state.url) ?: title,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun TabListRow(tab: Tab, selected: Boolean, onSelect: () -> Unit, onClose: () -> Unit) {
    val state by tab.state.collectAsStateWithLifecycle()
    val favicon by tab.favicon.collectAsStateWithLifecycle()
    val title = tabTitle(state)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background)
            .clickable(onClick = onSelect)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteIcon(favicon, state.url, title, size = 20.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!Urls.isBlank(state.url)) {
                Text(
                    Urls.display(state.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        CloseTabButton(title, onClose)
    }
}

@Composable
private fun CloseTabButton(title: String, onClose: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(onClickLabel = "Close tab", onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Icon(BrowserIcons.Close, contentDescription = "Close $title", modifier = Modifier.size(16.dp))
    }
}

private const val DISMISS_FRACTION = 0.35f

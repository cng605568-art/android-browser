// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.history.HistoryEntry
import io.github.cng605568art.browser.tabs.FaviconLoader
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.SectionHeader
import io.github.cng605568art.browser.ui.components.SiteIcon
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Pages visited in normal tabs, newest first, grouped by day. Private tabs never appear here. */
@Composable
fun HistoryScreen(container: AppContainer, ui: BrowserUiController) {
    val context = LocalContext.current
    val version by container.history.version.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(PAGE_SIZE) }
    var clearing by remember { mutableStateOf(false) }
    val entries by produceState<List<HistoryEntry>?>(initialValue = null, filter, limit, version) {
        value = container.history.page(filter, limit)
    }
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 10
        }
    }
    LaunchedEffect(nearEnd, entries?.size) {
        val loaded = entries?.size ?: return@LaunchedEffect
        if (nearEnd && loaded >= limit) limit += PAGE_SIZE
    }
    val is24Hour = DateFormat.is24HourFormat(context)

    ScreenScaffold(
        title = "History",
        onBack = ui::closeScreen,
        actions = { ToolbarButton(BrowserIcons.Delete, "Clear history", { clearing = true }) },
    ) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = filter,
                onValueChange = {
                    filter = it
                    limit = PAGE_SIZE
                },
                placeholder = { Text("Search history") },
                leadingIcon = { Icon(BrowserIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
            val list = entries
            if (list != null && list.isEmpty()) {
                Text(
                    if (filter.isBlank()) "Pages you visit in normal tabs appear here. Private tabs are never recorded." else "Nothing in your history matches \"$filter\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                val days = list.orEmpty().groupBy { dayOf(it.lastVisited) }
                days.forEach { (day, dayEntries) ->
                    item(key = "day-$day") { SectionHeader(dayLabel(day)) }
                    items(dayEntries, key = { it.url }) { entry ->
                        HistoryRow(
                            entry = entry,
                            time = timeOf(entry.lastVisited, is24Hour),
                            favicons = container.favicons,
                            onOpen = { ui.load(entry.url) },
                            onOpenInNewTab = { ui.newTab(entry.url, private = false) },
                            onOpenInPrivateTab = { ui.newTab(entry.url, private = true) },
                            onCopy = {
                                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Link", entry.url))
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            },
                            onDelete = { container.history.delete(entry.url) },
                        )
                        Hairline(Modifier.padding(start = 56.dp))
                    }
                }
            }
        }
    }

    if (clearing) {
        ClearHistoryDialog(
            onDismiss = { clearing = false },
            onClear = { since ->
                clearing = false
                container.history.deleteSince(since)
                container.messages.show("History cleared")
            },
        )
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    time: String,
    favicons: FaviconLoader,
    onOpen: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onOpenInPrivateTab: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val favicon by produceState<Bitmap?>(initialValue = null, entry.url) { value = favicons.load(entry.url) }
    var menuOpen by remember { mutableStateOf(false) }
    val title = entry.title.ifBlank { Urls.display(entry.url) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteIcon(favicon, entry.url, title, size = 24.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$time · ${Urls.display(entry.url)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            ToolbarButton(BrowserIcons.More, "More for $title", { menuOpen = true })
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuItem("Open in new tab", BrowserIcons.OpenInNew) {
                    menuOpen = false
                    onOpenInNewTab()
                }
                MenuItem("Open in private tab", BrowserIcons.Private) {
                    menuOpen = false
                    onOpenInPrivateTab()
                }
                MenuItem("Copy link", BrowserIcons.Copy) {
                    menuOpen = false
                    onCopy()
                }
                MenuItem("Delete", BrowserIcons.Delete) {
                    menuOpen = false
                    onDelete()
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        onClick = onClick,
    )
}

private enum class ClearRange(val label: String) {
    HOUR("Last hour"),
    TODAY("Today"),
    WEEK("Last 7 days"),
    ALL("Everything"),
}

@Composable
private fun ClearHistoryDialog(onDismiss: () -> Unit, onClear: (sinceMillis: Long) -> Unit) {
    var range by remember { mutableStateOf(ClearRange.HOUR) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear history") },
        confirmButton = {
            TextButton(onClick = { onClear(sinceMillis(range)) }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column {
                ClearRange.entries.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { range = option },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = range == option, onClick = { range = option })
                        Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(
                    "Bookmarks, saved passwords and open tabs are kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
    )
}

private fun sinceMillis(range: ClearRange): Long {
    val now = System.currentTimeMillis()
    return when (range) {
        ClearRange.HOUR -> now - 60 * 60 * 1000L
        ClearRange.TODAY -> LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        ClearRange.WEEK -> now - 7 * 24 * 60 * 60 * 1000L
        ClearRange.ALL -> 0L
    }
}

private fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

private fun timeOf(millis: Long, is24Hour: Boolean): String {
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
}

private const val PAGE_SIZE = 200

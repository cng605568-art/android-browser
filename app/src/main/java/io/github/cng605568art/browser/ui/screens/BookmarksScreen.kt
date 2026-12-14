// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.bookmarks.Bookmark
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.tabs.FaviconLoader
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.SiteIcon
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons

@Composable
fun BookmarksScreen(container: AppContainer, ui: BrowserUiController) {
    val bookmarks by container.bookmarks.bookmarks.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    val visible = remember(bookmarks, filter) {
        val text = filter.trim()
        bookmarks
            .filter { text.isEmpty() || it.title.contains(text, true) || it.url.contains(text, true) || it.folder.contains(text, true) }
            .sortedWith(compareBy({ it.folder.lowercase() }, { it.title.lowercase() }))
    }

    ScreenScaffold(title = "Bookmarks", onBack = ui::closeScreen) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Search bookmarks") },
                leadingIcon = { Icon(BrowserIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
            if (visible.isEmpty()) {
                Text(
                    if (bookmarks.isEmpty()) "No bookmarks yet. Tap the star in the address bar or use the menu to add one." else "No bookmarks match \"$filter\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(visible, key = { it.id }) { bookmark ->
                    BookmarkRow(
                        bookmark = bookmark,
                        favicons = container.favicons,
                        onOpen = { ui.load(bookmark.url) },
                        onOpenInNewTab = { ui.newTab(bookmark.url) },
                        onEdit = { editing = bookmark },
                        onDelete = { container.bookmarks.remove(bookmark.id) },
                    )
                    Hairline(Modifier.padding(start = 56.dp))
                }
            }
        }
    }

    editing?.let { bookmark ->
        EditBookmarkDialog(
            bookmark = bookmark,
            onDismiss = { editing = null },
            onSave = { title, url ->
                container.bookmarks.edit(bookmark.id, title, url)
                editing = null
            },
        )
    }
}

@Composable
private fun BookmarkRow(
    bookmark: Bookmark,
    favicons: FaviconLoader,
    onOpen: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val favicon by produceState<Bitmap?>(initialValue = null, bookmark.url) { value = favicons.load(bookmark.url) }
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteIcon(favicon, bookmark.url, bookmark.title, size = 24.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(bookmark.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = if (bookmark.folder.isNotEmpty()) "${bookmark.folder} · ${Urls.display(bookmark.url)}" else Urls.display(bookmark.url)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            ToolbarButton(BrowserIcons.More, "More for ${bookmark.title}", { menuOpen = true })
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Open in new tab") },
                    leadingIcon = { Icon(BrowserIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuOpen = false
                        onOpenInNewTab()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Edit") },
                    leadingIcon = { Icon(BrowserIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(BrowserIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun EditBookmarkDialog(bookmark: Bookmark, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by remember { mutableStateOf(bookmark.title) }
    var url by remember { mutableStateOf(bookmark.url) }
    val valid = Urls.isWeb(url.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit bookmark") },
        confirmButton = { TextButton(onClick = { onSave(title.trim(), url.trim()) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Address") },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

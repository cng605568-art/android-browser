// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cng605568art.browser.bookmarks.Bookmark
import io.github.cng605568art.browser.tabs.FaviconLoader
import io.github.cng605568art.browser.ui.components.SiteIcon
import io.github.cng605568art.browser.ui.theme.BrowserIcons

/** What an empty tab shows: your bookmarks as one-tap tiles, and what private tabs do. */
@Composable
fun NewTabPage(
    bookmarks: List<Bookmark>,
    favicons: FaviconLoader,
    private: Boolean,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
            if (private) PrivateTabNotice()
            if (bookmarks.isEmpty()) {
                if (private) return@Column
                Text(
                    "Bookmarked pages appear here. Tap the star or use the menu to bookmark a page.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            Text("Bookmarks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = (maxWidth / TILE_WIDTH).toInt().coerceIn(3, 8)
                Column {
                    bookmarks.take(MAX_TILES).chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { bookmark ->
                                BookmarkTile(bookmark, favicons, Modifier.weight(1f)) { onOpen(bookmark.url) }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateTabNotice() {
    Row(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Icon(BrowserIcons.Private, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Private tab", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Kestrel won't save history from private tabs, and forgets their cookies, cache and site data " +
                    "when you close the last one. Downloads, bookmarks and saved passwords are kept. " +
                    "Websites and your network can still see what you visit.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BookmarkTile(bookmark: Bookmark, favicons: FaviconLoader, modifier: Modifier, onClick: () -> Unit) {
    val favicon by produceState<Bitmap?>(initialValue = null, bookmark.url) { value = favicons.load(bookmark.url) }
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SiteIcon(favicon, bookmark.url, bookmark.title, size = 36.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            bookmark.title,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private val TILE_WIDTH = 88.dp
private const val MAX_TILES = 32

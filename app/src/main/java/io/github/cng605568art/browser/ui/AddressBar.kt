// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cng605568art.browser.bookmarks.Bookmark
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.history.HistoryEntry
import io.github.cng605568art.browser.search.SearchEngine
import io.github.cng605568art.browser.tabs.Security
import io.github.cng605568art.browser.tabs.TabState
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.AddressTextStyle
import io.github.cng605568art.browser.ui.theme.BrowserIcons

/** The reader view button in the address field: shown on articles, highlighted while reading. */
data class ReaderButton(val active: Boolean, val onClick: () -> Unit)

/**
 * The address field: shows the current site compactly, turns into a text field when tapped.
 * Shared by the phone bottom bar and the desktop toolbar. Private tabs show a mask badge; in
 * reader view it shows the article's own address.
 */
@Composable
fun AddressField(
    state: TabState?,
    editing: Boolean,
    query: TextFieldState,
    onStartEditing: () -> Unit,
    onStopEditing: () -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    private: Boolean = false,
    articleUrl: String? = null,
    reader: ReaderButton? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val focusRequester = remember { FocusRequester() }
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (editing) Modifier else Modifier.clickable(onClickLabel = "Edit address", onClick = onStartEditing))
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (private) {
            Icon(BrowserIcons.Private, contentDescription = "Private tab", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
        }
        val (icon, iconTint) = securityIcon(state, editing, articleUrl)
        Icon(icon, contentDescription = securityDescription(state, articleUrl), modifier = Modifier.size(16.dp), tint = iconTint)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (editing) {
                // onFocusChanged also reports the initial unfocused state; only a real loss of focus ends editing.
                var hasBeenFocused by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                BasicTextField(
                    state = query,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = AddressTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        autoCorrectEnabled = false,
                    ),
                    onKeyboardAction = { onSubmit(query.text.toString()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { focus ->
                            if (focus.isFocused) hasBeenFocused = true else if (hasBeenFocused) onStopEditing()
                        },
                )
                if (query.text.isEmpty()) PlaceholderText()
            } else {
                val url = articleUrl ?: state?.url.orEmpty()
                if (Urls.isBlank(url)) {
                    PlaceholderText()
                } else {
                    Text(
                        text = Urls.display(url),
                        style = AddressTextStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (editing && query.text.isNotEmpty()) {
            ToolbarButton(BrowserIcons.Close, "Clear", onClick = { query.clearText() })
            return@Row
        }
        if (!editing && reader != null) {
            ToolbarButton(
                icon = BrowserIcons.Reader,
                contentDescription = if (reader.active) "Close reader view" else "Reader view",
                onClick = reader.onClick,
                tint = if (reader.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (trailing != null) {
            trailing()
        } else if (reader == null || editing) {
            Spacer(Modifier.width(12.dp))
        }
    }
}

@Composable
private fun PlaceholderText() {
    Text(
        "Search or enter address",
        style = AddressTextStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun securityIcon(state: TabState?, editing: Boolean, articleUrl: String?): Pair<ImageVector, androidx.compose.ui.graphics.Color> {
    val colors = MaterialTheme.colorScheme
    return when {
        editing || state == null || Urls.isBlank(state.url) -> BrowserIcons.Search to colors.onSurfaceVariant
        // Reader view is a local page; what matters is how the article itself was loaded.
        articleUrl != null -> (if (articleUrl.startsWith("https://")) BrowserIcons.Lock else BrowserIcons.Globe) to colors.onSurfaceVariant
        state.security == Security.SECURE -> BrowserIcons.Lock to colors.onSurfaceVariant
        state.security == Security.INSECURE -> BrowserIcons.Warning to colors.error
        else -> BrowserIcons.Globe to colors.onSurfaceVariant
    }
}

private fun securityDescription(state: TabState?, articleUrl: String?): String? = when {
    articleUrl != null -> "Reader view"
    else -> securityDescription(state)
}

private fun securityDescription(state: TabState?): String? = when (state?.security) {
    Security.SECURE -> "Secure connection"
    Security.INSECURE -> "Connection is not secure"
    else -> null
}

/**
 * Suggestions while typing: go to the typed address, search for it, matching bookmarks, and
 * matching pages from history (visited often or recently first).
 */
@Composable
fun SuggestionsPanel(
    query: String,
    engine: SearchEngine,
    bookmarks: List<Bookmark>,
    history: List<HistoryEntry>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = query.trim()
    val directUrl = remember(text) { Urls.directUrl(text) }
    val matches = remember(text, bookmarks) {
        if (text.isEmpty()) {
            bookmarks.takeLast(MAX_BOOKMARKS).reversed()
        } else {
            bookmarks.filter { it.title.contains(text, ignoreCase = true) || it.url.contains(text, ignoreCase = true) }
                .take(MAX_BOOKMARKS)
        }
    }
    Column(modifier.background(MaterialTheme.colorScheme.surface)) {
        Hairline()
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            if (directUrl != null) {
                item { SuggestionRow(BrowserIcons.Globe, Urls.display(directUrl), "Go to address") { onOpen(directUrl) } }
            }
            if (text.isNotEmpty()) {
                item {
                    SuggestionRow(BrowserIcons.Search, text, "Search with ${engine.name}") { onOpen(engine.searchUrl(text)) }
                }
            }
            items(matches, key = { "bookmark-${it.id}" }) { bookmark ->
                SuggestionRow(BrowserIcons.Bookmarks, bookmark.title, Urls.display(bookmark.url)) { onOpen(bookmark.url) }
            }
            val bookmarked = matches.map { it.url }.toSet()
            items(history.filterNot { it.url in bookmarked || it.url == directUrl }, key = { "history-${it.url}" }) { entry ->
                SuggestionRow(BrowserIcons.History, entry.title.ifBlank { Urls.display(entry.url) }, Urls.display(entry.url)) {
                    onOpen(entry.url)
                }
            }
        }
        Hairline()
    }
}

@Composable
private fun SuggestionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val MAX_BOOKMARKS = 6

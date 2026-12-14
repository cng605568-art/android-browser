// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cng605568art.browser.tabs.ContextMenuRequest
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.theme.BrowserIcons

/** Long-press actions for links and images inside a page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextMenuSheet(
    request: ContextMenuRequest,
    onDismiss: () -> Unit,
    onOpenInNewTab: (url: String, background: Boolean) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onDownload: (String) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            val heading = request.linkText?.takeIf { it.isNotBlank() } ?: request.linkUrl ?: request.mediaUrl.orEmpty()
            Text(
                heading,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            val secondary = request.linkUrl ?: request.mediaUrl
            if (secondary != null && secondary != heading) {
                Text(
                    secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
            }
            Hairline()

            fun choose(action: () -> Unit) {
                onDismiss()
                action()
            }

            request.linkUrl?.let { link ->
                ContextRow(BrowserIcons.OpenInNew, "Open in new tab") { choose { onOpenInNewTab(link, false) } }
                ContextRow(BrowserIcons.Tabs, "Open in background tab") { choose { onOpenInNewTab(link, true) } }
                ContextRow(BrowserIcons.Copy, "Copy link") { choose { onCopy(link) } }
                ContextRow(BrowserIcons.Share, "Share link") { choose { onShare(link) } }
                ContextRow(BrowserIcons.Download, "Download link") { choose { onDownload(link) } }
            }
            request.mediaUrl?.let { media ->
                if (request.linkUrl != null) Hairline()
                val noun = if (request.isImage) "image" else "media"
                ContextRow(BrowserIcons.OpenInNew, "Open $noun in new tab") { choose { onOpenInNewTab(media, false) } }
                ContextRow(BrowserIcons.Download, "Save $noun") { choose { onDownload(media) } }
                ContextRow(BrowserIcons.Copy, "Copy $noun address") { choose { onCopy(media) } }
                ContextRow(BrowserIcons.Share, "Share $noun") { choose { onShare(media) } }
            }
        }
    }
}

@Composable
private fun ContextRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

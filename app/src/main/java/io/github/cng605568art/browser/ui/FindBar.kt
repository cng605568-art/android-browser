// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.AddressTextStyle
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Find in page: searches as you type and highlights every match. Enter or the down arrow goes to
 * the next match, Shift+Enter or the up arrow to the previous one, Escape closes the bar.
 */
@Composable
fun FindBar(
    status: FindStatus?,
    focusRequests: SharedFlow<Unit>,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val query = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    val currentQueryChange by rememberUpdatedState(onQueryChange)

    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // The keyboard belongs to the find field; don't leave it open when the bar closes.
    DisposableEffect(keyboard) { onDispose { keyboard?.hide() } }
    LaunchedEffect(focusRequests) {
        focusRequests.collect {
            query.setTextAndSelectAll(query.text.toString())
            focusRequester.requestFocus()
        }
    }
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() }.distinctUntilChanged().collect { currentQueryChange(it) }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = 12.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(BrowserIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    state = query,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = AddressTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                    onKeyboardAction = { onNext() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.Enter, Key.NumPadEnter -> {
                                    if (event.isShiftPressed) onPrevious() else onNext()
                                    true
                                }
                                Key.Escape -> {
                                    onClose()
                                    true
                                }
                                else -> false
                            }
                        },
                )
                if (query.text.isEmpty()) {
                    Text("Find in page", style = AddressTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            if (query.text.isNotEmpty() && status != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (status.found) "${status.current} of ${status.total}" else "No matches",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (status.found) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            }
        }
        val matches = status?.found == true
        ToolbarButton(BrowserIcons.ChevronUp, "Previous match", onPrevious, enabled = matches)
        ToolbarButton(BrowserIcons.ChevronDown, "Next match", onNext, enabled = matches)
        ToolbarButton(BrowserIcons.Close, "Close find in page", onClose)
    }
}

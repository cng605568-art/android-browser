// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cng605568art.browser.extensions.ExtensionAction
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.theme.BrowserIcons

/** One menu entry, rendered as a sheet row on phones and a dropdown item on wide screens. */
data class MenuEntry(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val checked: Boolean? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneMenuSheet(
    entries: List<MenuEntry>,
    actions: List<ExtensionAction>,
    onAction: (ExtensionAction) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            if (actions.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    actions.forEach { action ->
                        Column(
                            modifier = Modifier
                                .width(76.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    onDismiss()
                                    onAction(action)
                                }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ExtensionActionIcon(action, size = 28)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                action.title,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
                Hairline()
            }
            entries.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(enabled = entry.enabled) {
                            onDismiss()
                            entry.onClick()
                        }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (entry.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    Icon(entry.icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = tint)
                    Spacer(Modifier.width(18.dp))
                    Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = tint, modifier = Modifier.weight(1f))
                    if (entry.checked != null) {
                        Checkbox(checked = entry.checked, onCheckedChange = null, enabled = entry.enabled)
                    }
                }
            }
        }
    }
}

/** Dropdown items for the desktop toolbar's menu button. */
@Composable
fun DesktopMenuItems(entries: List<MenuEntry>, onDismiss: () -> Unit) {
    entries.forEach { entry ->
        DropdownMenuItem(
            text = { Text(entry.label, style = MaterialTheme.typography.bodyMedium) },
            onClick = {
                onDismiss()
                entry.onClick()
            },
            enabled = entry.enabled,
            leadingIcon = { Icon(entry.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (entry.checked != null) {
                { Checkbox(checked = entry.checked, onCheckedChange = null, enabled = entry.enabled) }
            } else {
                null
            },
            modifier = Modifier.widthIn(min = 220.dp),
        )
    }
}

/** An add-on's toolbar icon with its badge (uBlock Origin's blocked-request count). */
@Composable
fun ExtensionActionIcon(action: ExtensionAction, size: Int = 20) {
    Box {
        val icon = action.icon
        if (icon != null) {
            Image(icon.asImageBitmap(), contentDescription = action.title, modifier = Modifier.size(size.dp))
        } else {
            Icon(BrowserIcons.Extensions, contentDescription = action.title, modifier = Modifier.size(size.dp))
        }
        val badge = action.badgeText
        if (badge != null) {
            Text(
                text = badge,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                maxLines = 1,
                color = action.badgeTextColor?.let { Color(it) } ?: Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 6.dp, y = 4.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(action.badgeColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 3.dp),
            )
        }
    }
}

@Composable
fun ExtensionActionButton(action: ExtensionAction, onClick: () -> Unit) {
    IconButton(onClick = onClick) { ExtensionActionIcon(action) }
}

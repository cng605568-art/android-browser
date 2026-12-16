// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cng605568art.browser.tabs.TabState
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Phone toolbar at the bottom, within thumb reach. Swipe the address bar left or right to change
 * tabs, swipe it up to open the tab switcher.
 */
@Composable
fun PhoneBottomBar(
    state: TabState?,
    tabCount: Int,
    private: Boolean,
    articleUrl: String?,
    reader: ReaderButton?,
    editing: Boolean,
    query: TextFieldState,
    onStartEditing: () -> Unit,
    onStopEditing: () -> Unit,
    onSubmit: (String) -> Unit,
    onReloadOrStop: () -> Unit,
    onSwitchTab: (delta: Int) -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }

    Row(
        modifier = modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AddressField(
            state = state,
            editing = editing,
            query = query,
            onStartEditing = onStartEditing,
            onStopEditing = onStopEditing,
            onSubmit = onSubmit,
            private = private,
            articleUrl = articleUrl,
            reader = reader,
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { translationX = offset.value }
                .pointerInput(editing, tabCount) {
                    if (editing) return@pointerInput
                    var dragX = 0f
                    var dragY = 0f
                    val threshold = SWIPE_THRESHOLD_DP.dp.toPx()
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, settle) } },
                        onDragEnd = {
                            val horizontal = abs(dragX) > abs(dragY)
                            when {
                                !horizontal && dragY < -threshold -> {
                                    scope.launch { offset.animateTo(0f, settle) }
                                    onOpenTabs()
                                }
                                horizontal && abs(dragX) > threshold && tabCount > 1 -> scope.launch {
                                    val direction = if (dragX < 0) -1f else 1f
                                    val exit = size.width * 0.6f * direction
                                    offset.animateTo(exit, spring(stiffness = Spring.StiffnessMediumLow))
                                    onSwitchTab(if (dragX < 0) 1 else -1)
                                    offset.snapTo(-exit)
                                    offset.animateTo(0f, settle)
                                }
                                else -> scope.launch { offset.animateTo(0f, settle) }
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                        if (abs(dragX) > abs(dragY)) {
                            scope.launch { offset.snapTo(dragX * DRAG_FOLLOW) }
                        }
                    }
                },
            trailing = {
                val loading = state?.loading == true
                ToolbarButton(
                    icon = if (loading) BrowserIcons.Close else BrowserIcons.Reload,
                    contentDescription = if (loading) "Stop loading" else "Reload",
                    onClick = onReloadOrStop,
                )
            },
        )
        if (editing) {
            TextButton(onClick = onStopEditing) { Text("Cancel") }
        } else {
            TabCountButton(tabCount, private, onOpenTabs)
            ToolbarButton(BrowserIcons.More, "Menu", onOpenMenu)
        }
    }
}

/** Tab count; filled in for private tabs, so the mode is visible at a glance. */
@Composable
fun TabCountButton(count: Int, private: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(if (private) colors.onSurface else Color.Transparent)
                .border(1.75.dp, colors.onSurface, MaterialTheme.shapes.extraSmall)
                .semantics { contentDescription = if (private) "$count private tabs" else "$count tabs" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (count > 99) "∞" else count.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (private) colors.surface else colors.onSurface,
            )
        }
    }
}

private val settle = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
private const val SWIPE_THRESHOLD_DP = 56
private const val DRAG_FOLLOW = 0.6f

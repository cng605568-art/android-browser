// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.extensions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cng605568art.browser.ui.GeckoViewHost
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import org.mozilla.geckoview.BasicSelectionActionDelegate

/**
 * Hosts add-on popups (uBlock Origin's panel, Bitwarden, Dark Reader, Tampermonkey) in a real
 * GeckoView: a bottom panel on phones that can be dragged taller or shorter (or down to close),
 * and a panel anchored under the toolbar on wide screens with a resize handle at its bottom.
 */
@Composable
fun ExtensionPopupHost(
    popup: ExtensionPopup?,
    wide: Boolean,
    topOffset: Dp,
    onDismiss: () -> Unit,
) {
    // Keeps showing the last popup while the panel animates out.
    val lastPopup = remember { mutableStateOf(popup) }
    if (popup != null) SideEffect { lastPopup.value = popup }
    val shown = popup ?: lastPopup.value
    val visible = popup != null

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close add-on panel",
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(if (wide) Alignment.TopEnd else Alignment.BottomCenter),
            enter = if (wide) {
                fadeIn(tween(120)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f))
            } else {
                slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it }
            },
            exit = if (wide) {
                fadeOut(tween(100)) + scaleOut(targetScale = 0.95f, transformOrigin = TransformOrigin(1f, 0f))
            } else {
                slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it }
            },
        ) {
            val current = shown
            if (current != null) {
                if (wide) AnchoredPanel(current, topOffset, onDismiss) else BottomPanel(current, onDismiss)
            }
        }
    }
}

/** Copy and paste in popups (password managers, filter editors). */
@Composable
private fun SelectionToolbar(popup: ExtensionPopup) {
    val activity = LocalActivity.current
    LaunchedEffect(popup.session, activity) {
        if (activity != null && popup.session.selectionActionDelegate == null) {
            popup.session.setSelectionActionDelegate(BasicSelectionActionDelegate(activity))
        }
    }
}

@Composable
private fun BottomPanel(popup: ExtensionPopup, onDismiss: () -> Unit) {
    SelectionToolbar(popup)
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val minHeight = 200.dp
    val maxHeight = screenHeight * 0.92f
    var height by remember { mutableStateOf(screenHeight * 0.62f) }
    val dragState = rememberDraggableState { delta ->
        height = (height - with(density) { delta.toDp() }).coerceIn(minHeight * 0.6f, maxHeight)
    }
    Surface(
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.navigationBarsPadding().height(height)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { if (height < minHeight) onDismiss() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.outline),
                )
            }
            PanelHeader(popup.title, onDismiss)
            GeckoViewHost(
                session = popup.session,
                background = MaterialTheme.colorScheme.surface,
                textureBackend = true,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun AnchoredPanel(popup: ExtensionPopup, topOffset: Dp, onDismiss: () -> Unit) {
    SelectionToolbar(popup)
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val maxHeight = (screenHeight - topOffset - 16.dp).coerceAtLeast(240.dp)
    var height by remember { mutableStateOf(DEFAULT_PANEL_HEIGHT.coerceAtMost(maxHeight)) }
    val resizeState = rememberDraggableState { delta ->
        height = (height + with(density) { delta.toDp() }).coerceIn(240.dp, maxHeight)
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 8.dp,
        modifier = Modifier.padding(top = topOffset, end = 8.dp).width(PANEL_WIDTH),
    ) {
        Column(Modifier.height(height)) {
            PanelHeader(popup.title, onDismiss)
            GeckoViewHost(
                session = popup.session,
                background = MaterialTheme.colorScheme.surface,
                textureBackend = true,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            Hairline()
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .draggable(state = resizeState, orientation = Orientation.Vertical),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 28.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.outline),
                )
            }
        }
    }
}

@Composable
private fun PanelHeader(title: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ToolbarButton(BrowserIcons.Close, "Close", onDismiss)
    }
    Hairline()
}

private val PANEL_WIDTH = 400.dp
private val DEFAULT_PANEL_HEIGHT = 560.dp

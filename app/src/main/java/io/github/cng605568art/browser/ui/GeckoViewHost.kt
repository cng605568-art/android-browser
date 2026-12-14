// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/**
 * One GeckoView that shows whichever tab is selected. Switching tabs swaps the session instead of
 * creating views, so tabs keep their state and switching is instant.
 */
@Composable
fun GeckoViewHost(
    session: GeckoSession?,
    background: Color,
    modifier: Modifier = Modifier,
    /** Told about the view when it is created and released, for screenshots of the page. */
    onViewChanged: ((GeckoView?) -> Unit)? = null,
    textureBackend: Boolean = false,
) {
    val backgroundArgb = background.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            GeckoView(context).also { view ->
                if (textureBackend) view.setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
                onViewChanged?.invoke(view)
            }
        },
        update = { view ->
            if (session != null && view.session !== session) {
                if (view.session != null) view.releaseSession()
                view.coverUntilFirstPaint(backgroundArgb)
                view.setSession(session)
            }
        },
        onRelease = { view ->
            if (view.session != null) view.releaseSession()
            onViewChanged?.invoke(null)
        },
    )
}

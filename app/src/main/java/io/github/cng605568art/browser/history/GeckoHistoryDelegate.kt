// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.history

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.HistoryDelegate

/**
 * GeckoView has no history store of its own; it reports visits here and asks which links were
 * visited before. Attached to normal tabs only, so private tabs leave no trace.
 */
class GeckoHistoryDelegate(
    private val history: HistoryRepository,
    private val scope: CoroutineScope,
) : HistoryDelegate {

    override fun onVisited(session: GeckoSession, url: String, lastVisitedURL: String?, flags: Int): GeckoResult<Boolean>? {
        val topLevel = flags and HistoryDelegate.VISIT_TOP_LEVEL != 0
        val skipped = HistoryDelegate.VISIT_REDIRECT_SOURCE or
            HistoryDelegate.VISIT_REDIRECT_SOURCE_PERMANENT or
            HistoryDelegate.VISIT_UNRECOVERABLE_ERROR
        if (!topLevel || flags and skipped != 0) return GeckoResult.fromValue(false)
        history.recordVisit(url, title = null)
        return GeckoResult.fromValue(true)
    }

    override fun getVisited(session: GeckoSession, urls: Array<String>): GeckoResult<BooleanArray>? {
        val result = GeckoResult<BooleanArray>()
        scope.launch { result.complete(history.visited(urls.toList())) }
        return result
    }
}

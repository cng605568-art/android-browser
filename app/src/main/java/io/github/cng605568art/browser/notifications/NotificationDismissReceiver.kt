// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.IntentCompat
import io.github.cng605568art.browser.BrowserApplication
import org.mozilla.geckoview.WebNotification

/** A site's notification was swiped away; the page is told it closed. Not exported. */
class NotificationDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WebNotifications.ACTION_DISMISSED) return
        val notification = IntentCompat.getParcelableExtra(intent, WebNotifications.EXTRA_NOTIFICATION, WebNotification::class.java)
        if (notification == null) {
            Log.w(TAG, "Dismissed notification without its details")
            return
        }
        val app = context.applicationContext as BrowserApplication
        if (app.startupFailure != null) return
        app.container.notifications.onSwipedAway(notification)
    }

    private companion object {
        const val TAG = "NotificationDismiss"
    }
}

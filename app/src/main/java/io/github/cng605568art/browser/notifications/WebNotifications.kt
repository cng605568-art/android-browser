// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import io.github.cng605568art.browser.MainActivity
import io.github.cng605568art.browser.R
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.core.await
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError

/**
 * Shows notifications from sites the user allowed, as Android notifications. Tapping one
 * opens the browser and tells the page; swiping it away tells the page too. Sites can notify
 * while the browser is running (open or in the background). Push messages for closed sites
 * (Web Push) would need Google's Firebase service, which this browser does not include.
 */
class WebNotifications(
    private val context: Context,
    runtime: GeckoRuntime,
    private val scope: CoroutineScope,
) : WebNotificationDelegate {

    private val manager = NotificationManagerCompat.from(context)
    private val executor = GeckoWebExecutor(runtime)
    private val ids = HashMap<String, Int>()
    private var nextId = FIRST_ID

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Website notifications", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Notifications from websites you allowed"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    /** Whether Android lets the browser show notifications at all (Android 13+ asks the user). */
    fun androidAllowsNotifications(): Boolean = manager.areNotificationsEnabled()

    override fun onShowNotification(notification: WebNotification) {
        if (!manager.areNotificationsEnabled()) {
            // Tell the page the notification is gone, so it isn't left waiting.
            notification.dismiss()
            return
        }
        val id = ids.getOrPut(notification.tag) { nextId++ }
        if (!post(id, build(notification, id, icon = null))) {
            ids.remove(notification.tag)
            notification.dismiss()
            return
        }
        notification.show()
        val imageUrl = notification.imageUrl
        if (!imageUrl.isNullOrBlank()) {
            scope.launch {
                val icon = loadIcon(imageUrl, notification.privateBrowsing) ?: return@launch
                // Only update it if the site hasn't closed it in the meantime.
                if (ids[notification.tag] == id) post(id, build(notification, id, icon))
            }
        }
    }

    override fun onCloseNotification(notification: WebNotification) {
        ids.remove(notification.tag)?.let(manager::cancel)
    }

    /** The notification was tapped (or one of its buttons); [action] is the button's name. */
    fun onClicked(notification: WebNotification, action: String?) {
        if (action != null) notification.click(action) else notification.click()
        // Tapping removes it from the screen, so the page must hear that it closed.
        notification.dismiss()
        ids.remove(notification.tag)
    }

    fun onSwipedAway(notification: WebNotification) {
        notification.dismiss()
        ids.remove(notification.tag)
    }

    private fun build(notification: WebNotification, id: Int, icon: Bitmap?): NotificationCompat.Builder {
        val site = Urls.siteKey(notification.source ?: notification.origin) ?: notification.origin
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notification.title?.takeIf { it.isNotBlank() } ?: site)
            .setContentText(notification.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.text))
            .setSubText(site)
            .setAutoCancel(true)
            .setSilent(notification.silent)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setContentIntent(activityIntent(notification, id, requestCode = id * ACTION_SLOTS, action = null))
            .setDeleteIntent(dismissIntent(notification, id))
        if (icon != null) builder.setLargeIcon(icon)
        notification.actions.take(MAX_ACTIONS).forEachIndexed { index, action ->
            builder.addAction(0, action.title, activityIntent(notification, id, id * ACTION_SLOTS + index + 1, action.name))
        }
        return builder
    }

    private fun activityIntent(notification: WebNotification, id: Int, requestCode: Int, action: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_CLICK)
            .putExtra(EXTRA_NOTIFICATION, notification)
            .putExtra(EXTRA_NOTIFICATION_ID, id)
        if (action != null) intent.putExtra(EXTRA_ACTION, action)
        return PendingIntent.getActivity(
            context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun dismissIntent(notification: WebNotification, id: Int): PendingIntent {
        val intent = Intent(context, NotificationDismissReceiver::class.java)
            .setAction(ACTION_DISMISSED)
            .putExtra(EXTRA_NOTIFICATION, notification)
        return PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** Returns false when Android refused, for example because notifications were just turned off. */
    private fun post(id: Int, builder: NotificationCompat.Builder): Boolean =
        try {
            manager.notify(id, builder.build())
            true
        } catch (e: SecurityException) {
            false
        }

    private suspend fun loadIcon(url: String, private: Boolean): Bitmap? {
        val request = WebRequest.Builder(url).header("Accept", "image/*").build()
        val flags = if (private) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE
        val response = try {
            executor.fetch(request, flags).await()
        } catch (e: WebRequestError) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (response == null || response.statusCode !in 200..299) return null
        val body = response.body ?: return null
        return withContext(Dispatchers.IO) {
            try {
                body.use { BitmapFactory.decodeStream(it) }
            } catch (e: IOException) {
                null
            }
        }
    }

    companion object {
        const val ACTION_CLICK = "io.github.cng605568art.browser.action.WEB_NOTIFICATION_CLICK"
        const val ACTION_DISMISSED = "io.github.cng605568art.browser.action.WEB_NOTIFICATION_DISMISSED"
        const val EXTRA_NOTIFICATION = "web_notification"
        const val EXTRA_NOTIFICATION_ID = "web_notification_id"
        const val EXTRA_ACTION = "web_notification_action"
        private const val CHANNEL_ID = "web_notifications"
        private const val FIRST_ID = 10_000
        private const val MAX_ACTIONS = 2
        private const val ACTION_SLOTS = 4
    }
}

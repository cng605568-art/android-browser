// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.permissions

import android.Manifest
import android.os.Build
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.notifications.WebNotifications
import io.github.cng605568art.browser.prompts.PromptController
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaCallback
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource

/**
 * Asks before a site uses location, camera, microphone, notifications, DRM or storage, and wires
 * in Android's own permissions. Gecko remembers each answer per site; Settings > Site permissions
 * lists and resets them.
 */
class SitePermissionDelegate(
    private val prompts: PromptController,
    private val broker: PermissionBroker,
    private val notifications: WebNotifications,
    private val messages: UserMessages,
) : GeckoSession.PermissionDelegate {

    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<String>?,
        callback: GeckoSession.PermissionDelegate.Callback,
    ) {
        val needed = permissions?.toList().orEmpty()
        broker.request(needed) { granted -> if (granted) callback.grant() else callback.reject() }
    }

    override fun onContentPermissionRequest(
        session: GeckoSession,
        perm: ContentPermission,
    ): GeckoResult<Int>? {
        val automatic = when (perm.permission) {
            // Muted autoplay is harmless; sound only starts after the user presses play.
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> ContentPermission.VALUE_ALLOW
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> ContentPermission.VALUE_DENY
            GeckoSession.PermissionDelegate.PERMISSION_XR -> ContentPermission.VALUE_DENY
            else -> null
        }
        if (automatic != null) return GeckoResult.fromValue(automatic)
        if (perm.permission == GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION) {
            return askForNotifications(perm)
        }

        val action = describe(perm.permission) ?: return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
        val site = Urls.siteKey(perm.uri) ?: perm.uri
        val result = GeckoResult<Int>()
        prompts.confirm(
            title = "Allow $site to $action?",
            message = null,
            confirmLabel = "Allow",
            dismissLabel = "Block",
        ) { allowed ->
            result.complete(if (allowed) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
        }
        return result
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<MediaSource>?,
        audio: Array<MediaSource>?,
        callback: MediaCallback,
    ) {
        val camera = video?.firstOrNull { it.source == MediaSource.SOURCE_CAMERA }
        val microphone = audio?.firstOrNull { it.source == MediaSource.SOURCE_MICROPHONE }
        if (camera == null && microphone == null) {
            callback.reject()
            return
        }
        val what = when {
            camera != null && microphone != null -> "use your camera and microphone"
            camera != null -> "use your camera"
            else -> "use your microphone"
        }
        val site = Urls.siteKey(uri) ?: uri
        prompts.confirm(
            title = "Allow $site to $what?",
            message = null,
            confirmLabel = "Allow",
            dismissLabel = "Block",
        ) { allowed ->
            if (!allowed) {
                callback.reject()
                return@confirm
            }
            val android = buildList {
                if (camera != null) add(Manifest.permission.CAMERA)
                if (microphone != null) add(Manifest.permission.RECORD_AUDIO)
            }
            broker.request(android) { granted ->
                if (granted) callback.grant(camera, microphone) else callback.reject()
            }
        }
    }

    private fun askForNotifications(perm: ContentPermission): GeckoResult<Int> {
        val site = Urls.siteKey(perm.uri) ?: perm.uri
        val result = GeckoResult<Int>()
        prompts.confirm(
            title = "Allow $site to send notifications?",
            message = "They appear while Kestrel is open or running in the background. " +
                "You can turn them off again in Settings > Site permissions.",
            confirmLabel = "Allow",
            dismissLabel = "Block",
        ) { allowed ->
            if (!allowed) {
                result.complete(ContentPermission.VALUE_DENY)
                return@confirm
            }
            val android = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            }
            broker.request(android) { granted ->
                val shown = granted && notifications.androidAllowsNotifications()
                if (!shown) messages.show("Notifications for Kestrel are turned off in Android settings.")
                result.complete(if (shown) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
            }
        }
        return result
    }

    private fun describe(permission: Int): String? = when (permission) {
        GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "know your location"
        GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "store data permanently on this device"
        GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "play DRM-protected media"
        GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "use its cookies on this site"
        GeckoSession.PermissionDelegate.PERMISSION_TRACKING -> "use cookies across sites"
        GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS -> "access devices on your local network"
        GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> "access apps and services on this device"
        else -> null
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.cng605568art.browser.AppContainer
import io.github.cng605568art.browser.core.Urls
import io.github.cng605568art.browser.core.await
import io.github.cng605568art.browser.ui.BrowserUiController
import io.github.cng605568art.browser.ui.components.Hairline
import io.github.cng605568art.browser.ui.components.ScreenScaffold
import io.github.cng605568art.browser.ui.components.SectionHeader
import io.github.cng605568art.browser.ui.components.SettingRow
import io.github.cng605568art.browser.ui.components.ToolbarButton
import io.github.cng605568art.browser.ui.theme.BrowserIcons
import kotlinx.coroutines.CancellationException
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** Every allow or block answer Gecko remembers for a site, with a way to reset each one. */
@Composable
fun SitePermissionsScreen(container: AppContainer, ui: BrowserUiController) {
    var reloads by remember { mutableIntStateOf(0) }
    val permissions by produceState<List<ContentPermission>?>(initialValue = null, reloads) {
        value = try {
            container.runtime.storageController.getAllPermissions().await().orEmpty()
                .filter { !it.privateMode && it.value != ContentPermission.VALUE_PROMPT && label(it.permission) != null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            container.messages.show("Couldn't read site permissions: ${e.message ?: e.javaClass.simpleName}")
            emptyList()
        }
    }

    ScreenScaffold(title = "Site permissions", onBack = ui::closeScreen) {
        val list = permissions
        val bySite = remember(list) {
            list.orEmpty().groupBy { Urls.siteKey(it.uri) ?: it.uri }.toSortedMap()
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (list != null && list.isEmpty()) {
                item {
                    Text(
                        "No site has been allowed or blocked yet. Sites ask when they want your location, " +
                            "notifications and similar access.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            bySite.forEach { (site, sitePermissions) ->
                item(key = "site-$site") { SectionHeader(site) }
                items(sitePermissions, key = { "${it.uri}|${it.permission}|${it.contextId}" }) { permission ->
                    val name = label(permission.permission) ?: return@items
                    val allowed = permission.value == ContentPermission.VALUE_ALLOW
                    SettingRow(
                        title = name,
                        subtitle = if (allowed) "Allowed" else "Blocked",
                        icon = if (permission.permission == PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION) {
                            BrowserIcons.Notifications
                        } else {
                            BrowserIcons.Permissions
                        },
                        trailing = {
                            ToolbarButton(
                                BrowserIcons.Delete,
                                "Reset $name for $site",
                                {
                                    // Back to "ask": the site has to request it again.
                                    container.runtime.storageController.setPermission(permission, ContentPermission.VALUE_PROMPT)
                                    reloads++
                                },
                            )
                        },
                    )
                }
                item(key = "line-$site") { Hairline() }
            }
        }
    }
}

private fun label(permission: Int): String? = when (permission) {
    PermissionDelegate.PERMISSION_GEOLOCATION -> "Location"
    PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "Notifications"
    PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "Keep data permanently"
    PermissionDelegate.PERMISSION_XR -> "Virtual reality"
    PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> "Muted autoplay"
    PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> "Autoplay with sound"
    PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "DRM-protected media"
    PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "Cookies on other sites"
    PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS -> "Local network devices"
    PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> "Apps on this device"
    else -> null
}

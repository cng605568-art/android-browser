// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.permissions

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Android runtime permission requests from anywhere in the app (GeckoView, downloads). The
 * Compose host launches the system dialog for the first pending request and reports back.
 */
class PermissionBroker(private val context: Context) {

    class Request internal constructor(
        val permissions: List<String>,
        internal val onResult: (Boolean) -> Unit,
    )

    private val queue = MutableStateFlow<List<Request>>(emptyList())
    val pending: StateFlow<List<Request>> = queue.asStateFlow()

    fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Calls [onResult] with true only when every permission is granted. */
    fun request(permissions: List<String>, onResult: (Boolean) -> Unit) {
        val missing = permissions.filterNot(::isGranted)
        if (missing.isEmpty()) {
            onResult(true)
            return
        }
        queue.update { it + Request(missing, onResult) }
    }

    fun complete(request: Request, results: Map<String, Boolean>) {
        queue.update { list -> list.filterNot { it === request } }
        request.onResult(request.permissions.all { results[it] == true || isGranted(it) })
    }
}

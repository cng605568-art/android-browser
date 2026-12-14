// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.downloads

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import io.github.cng605568art.browser.core.UserMessage
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.permissions.PermissionBroker
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.mozilla.geckoview.WebResponse

/** A response Gecko could not display (a file to save), waiting for [DownloadService]. */
class PendingDownload(
    val id: Int,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val response: WebResponse,
)

class DownloadController(
    private val context: Context,
    private val messages: UserMessages,
    private val permissions: PermissionBroker,
) {
    private val pending = ConcurrentHashMap<Int, PendingDownload>()
    private val ids = AtomicInteger(FIRST_ID)

    fun enqueue(response: WebResponse) {
        if (response.body == null) {
            messages.show("Download failed: the server sent no data.")
            return
        }
        response.setReadTimeoutMillis(READ_TIMEOUT_MS)
        val download = PendingDownload(
            id = ids.incrementAndGet(),
            fileName = fileName(response),
            mimeType = mimeType(response),
            totalBytes = header(response, "Content-Length")?.toLongOrNull() ?: -1L,
            response = response,
        )
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        permissions.request(wanted) {
            // Notifications are optional (progress just isn't shown); storage access on Android 8-9 is not.
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                !permissions.isGranted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            ) {
                discard(download)
                messages.show("Saving downloads needs storage access on this Android version.")
            } else {
                start(download)
            }
        }
    }

    internal fun take(id: Int): PendingDownload? = pending.remove(id)

    internal fun reportFinished(fileName: String, uri: Uri, mimeType: String) {
        messages.show(UserMessage("Downloaded $fileName", "Open") { open(uri, mimeType) })
    }

    internal fun reportFailed(fileName: String, reason: String) {
        messages.show("Download of $fileName failed: $reason")
    }

    fun open(uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            messages.show("No installed app can open this type of file.")
        }
    }

    private fun start(download: PendingDownload) {
        pending[download.id] = download
        ContextCompat.startForegroundService(context, DownloadService.intent(context, download.id))
        messages.show("Downloading ${download.fileName}")
    }

    private fun discard(download: PendingDownload) {
        try {
            download.response.body?.close()
        } catch (e: IOException) {
            messages.show("Couldn't cancel the download cleanly: ${e.message}")
        }
    }

    private fun header(response: WebResponse, name: String): String? =
        response.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    private fun mimeType(response: WebResponse): String {
        val declared = header(response, "Content-Type")?.substringBefore(';')?.trim()?.lowercase()
        if (!declared.isNullOrEmpty() && declared != "application/octet-stream") return declared
        val extension = fileName(response).substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
    }

    private fun fileName(response: WebResponse): String {
        val disposition = header(response, "Content-Disposition").orEmpty()
        val encoded = Regex("filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.get(1)
            ?.let(::decodePercent)
        val quoted = Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(disposition)?.groupValues?.get(1)
        val bare = Regex("filename\\s*=\\s*([^;\"]+)", RegexOption.IGNORE_CASE).find(disposition)?.groupValues?.get(1)
        val fromUrl = Uri.parse(response.uri).lastPathSegment
        var name = sequenceOf(encoded, quoted, bare, fromUrl)
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .firstOrNull() ?: "download"
        name = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim('.', ' ').take(MAX_NAME_LENGTH)
        if (name.isEmpty()) name = "download"
        if (!name.contains('.')) {
            val type = header(response, "Content-Type")?.substringBefore(';')?.trim()
            MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { name = "$name.$it" }
        }
        return name
    }

    /** RFC 5987 filename*= value; a malformed one is ignored so the next naming source is used. */
    private fun decodePercent(value: String): String? =
        try {
            URLDecoder.decode(value.trim(), "UTF-8")
        } catch (e: IllegalArgumentException) {
            null
        }

    private companion object {
        const val FIRST_ID = 1000
        const val MAX_NAME_LENGTH = 120
        const val READ_TIMEOUT_MS = 120_000L
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.downloads

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.cng605568art.browser.BrowserApplication
import io.github.cng605568art.browser.R
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Saves downloads to the public Downloads folder while showing progress, as a foreground
 * service so transfers continue after the user leaves the browser.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicInteger(0)

    private val controller: DownloadController
        get() = (application as BrowserApplication).container.downloads

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        ServiceCompat.startForeground(
            this,
            FOREGROUND_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(getString(R.string.app_name))
                .setContentText("Downloading files")
                .setOngoing(true)
                .setSilent(true)
                .build(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )

        val download = intent?.getIntExtra(EXTRA_ID, -1)?.let(controller::take)
        if (download == null) {
            stopWhenIdle()
            return START_NOT_STICKY
        }
        running.incrementAndGet()
        scope.launch {
            try {
                save(download)
            } finally {
                running.decrementAndGet()
                withContext(Dispatchers.Main) { stopWhenIdle() }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun stopWhenIdle() {
        if (running.get() == 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun save(download: PendingDownload) {
        val target = try {
            createTarget(download)
        } catch (e: IOException) {
            fail(download, e.message ?: "couldn't create the file")
            return
        }
        try {
            val body = download.response.body ?: throw IOException("the server sent no data")
            body.use { input ->
                target.output.use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var copied = 0L
                    var lastUpdate = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate > PROGRESS_INTERVAL_MS) {
                            lastUpdate = now
                            showProgress(download, copied)
                        }
                    }
                }
            }
            target.publish()
            showFinished(download, target.uri)
            controller.reportFinished(download.fileName, target.uri, download.mimeType)
        } catch (e: IOException) {
            target.discard()
            fail(download, e.message ?: "the connection was lost")
        }
    }

    private class Target(
        val uri: Uri,
        val output: OutputStream,
        val publish: () -> Unit,
        val discard: () -> Unit,
    )

    private fun createTarget(download: PendingDownload): Target {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, download.fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, download.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Android refused to create the file in Downloads")
            val output = resolver.openOutputStream(uri) ?: throw IOException("Android refused to open the file for writing")
            return Target(
                uri = uri,
                output = output,
                publish = {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                },
                discard = { resolver.delete(uri, null, null) },
            )
        }
        @Suppress("DEPRECATION")
        val directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("the Downloads folder is not available")
        val file = uniqueFile(directory, download.fileName)
        return Target(
            uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file),
            output = FileOutputStream(file),
            publish = { MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), arrayOf(download.mimeType), null) },
            discard = { file.delete() },
        )
    }

    private fun uniqueFile(directory: File, name: String): File {
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var candidate = File(directory, name)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "$base ($counter)$extension")
            counter++
        }
        return candidate
    }

    private fun fail(download: PendingDownload, reason: String) {
        notifyIfAllowed(
            download.id,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(download.fileName)
                .setContentText("Download failed: $reason")
                .build(),
        )
        controller.reportFailed(download.fileName, reason)
    }

    private fun showProgress(download: PendingDownload, copied: Long) {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(download.fileName)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
        if (download.totalBytes > 0) {
            val percent = (copied * 100 / download.totalBytes).toInt().coerceIn(0, 100)
            builder.setProgress(100, percent, false).setContentText("$percent% · ${formatSize(copied)} of ${formatSize(download.totalBytes)}")
        } else {
            builder.setProgress(0, 0, true).setContentText(formatSize(copied))
        }
        notifyIfAllowed(download.id, builder.build())
    }

    private fun showFinished(download: PendingDownload, uri: Uri) {
        val open = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, download.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pendingIntent = PendingIntent.getActivity(
            this,
            download.id,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notifyIfAllowed(
            download.id,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(download.fileName)
                .setContentText("Download complete · tap to open")
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun notifyIfAllowed(id: Int, notification: android.app.Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(this).notify(id, notification)
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun formatSize(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(this, bytes)

    companion object {
        private const val EXTRA_ID = "download_id"
        private const val CHANNEL_ID = "downloads"
        private const val FOREGROUND_NOTIFICATION_ID = 1
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 500L

        fun intent(context: Context, id: Int): Intent =
            Intent(context, DownloadService::class.java).putExtra(EXTRA_ID, id)
    }
}

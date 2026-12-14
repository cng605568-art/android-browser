// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.backup

import android.content.Context
import android.net.Uri
import io.github.cng605568art.browser.bookmarks.Bookmark
import io.github.cng605568art.browser.bookmarks.BookmarkRepository
import io.github.cng605568art.browser.core.AppJson
import io.github.cng605568art.browser.settings.BrowserSettings
import io.github.cng605568art.browser.settings.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class BackupFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val exportedAt: Long,
    val settings: BrowserSettings,
    val bookmarks: List<Bookmark>,
)

private const val FORMAT = "kestrel-backup"

/**
 * Local export and import through files the user picks with Android's file picker: a JSON
 * backup of settings and bookmarks, and bookmarks.html for other browsers. No accounts, no servers.
 * Each call returns a message describing the outcome for the snackbar.
 */
class BackupManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val bookmarks: BookmarkRepository,
) {
    private val prettyJson = Json(AppJson) { prettyPrint = true }

    suspend fun exportBackup(target: Uri): String = guarded("Export") {
        val backup = BackupFile(
            exportedAt = System.currentTimeMillis(),
            settings = settings.current,
            bookmarks = bookmarks.bookmarks.value,
        )
        writeText(target, prettyJson.encodeToString(BackupFile.serializer(), backup))
        "Exported settings and ${backup.bookmarks.size} bookmarks"
    }

    suspend fun importBackup(source: Uri): String = guarded("Import") {
        val backup = AppJson.decodeFromString(BackupFile.serializer(), readText(source))
        if (backup.format != FORMAT) throw IllegalArgumentException("this isn't a Kestrel backup file")
        settings.replaceAll(backup.settings)
        val added = bookmarks.merge(backup.bookmarks)
        "Restored settings and added $added bookmarks"
    }

    suspend fun exportBookmarksHtml(target: Uri): String = guarded("Export") {
        val list = bookmarks.bookmarks.value
        writeText(target, NetscapeBookmarks.write(list))
        "Exported ${list.size} bookmarks"
    }

    suspend fun importBookmarksHtml(source: Uri): String = guarded("Import") {
        val parsed = NetscapeBookmarks.parse(readText(source))
        if (parsed.isEmpty()) throw IllegalArgumentException("no bookmarks were found in the file")
        val added = bookmarks.merge(parsed)
        "Imported $added new bookmarks (${parsed.size - added} were already saved)"
    }

    private suspend fun writeText(target: Uri, text: String) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(target, "wt")
            ?: throw IOException("the file could not be opened for writing")
        stream.use { it.write(text.toByteArray()) }
    }

    private suspend fun readText(source: Uri): String = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(source)
            ?: throw IOException("the file could not be opened")
        stream.use { it.readBytes().decodeToString() }
    }

    private suspend fun guarded(action: String, block: suspend () -> String): String =
        try {
            block()
        } catch (e: IOException) {
            "$action failed: ${e.message ?: "file error"}"
        } catch (e: SerializationException) {
            "$action failed: the file is damaged or not a backup"
        } catch (e: IllegalArgumentException) {
            "$action failed: ${e.message}"
        } catch (e: SecurityException) {
            "$action failed: the browser wasn't allowed to use that file"
        }
}

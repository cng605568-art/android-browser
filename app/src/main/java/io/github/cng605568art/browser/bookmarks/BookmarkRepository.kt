// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.bookmarks

import android.content.Context
import io.github.cng605568art.browser.core.JsonFileStore
import io.github.cng605568art.browser.core.PersistentValue
import io.github.cng605568art.browser.core.UserMessages
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
data class Bookmark(
    val id: String,
    val title: String,
    val url: String,
    /** Folder path such as "Work/Docs"; empty for top level. */
    val folder: String = "",
    val addedAt: Long,
)

class BookmarkRepository(context: Context, scope: CoroutineScope, messages: UserMessages) {

    private val persistent = PersistentValue(
        store = JsonFileStore(File(context.filesDir, "bookmarks.json"), ListSerializer(Bookmark.serializer())),
        scope = scope,
        messages = messages,
        label = "bookmarks",
        default = { emptyList() },
    )

    val bookmarks: StateFlow<List<Bookmark>> = persistent.value

    fun isBookmarked(url: String): Boolean = bookmarks.value.any { it.url == url }

    fun add(url: String, title: String, folder: String = "") {
        if (isBookmarked(url)) return
        val bookmark = Bookmark(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { url },
            url = url,
            folder = folder,
            addedAt = System.currentTimeMillis(),
        )
        persistent.update { it + bookmark }
    }

    fun removeUrl(url: String) {
        persistent.update { list -> list.filterNot { it.url == url } }
    }

    fun remove(id: String) {
        persistent.update { list -> list.filterNot { it.id == id } }
    }

    fun edit(id: String, title: String, url: String) {
        persistent.update { list ->
            list.map { if (it.id == id) it.copy(title = title.ifBlank { url }, url = url) else it }
        }
    }

    /** Adds bookmarks whose address isn't saved yet. Returns how many were added. */
    fun merge(incoming: List<Bookmark>): Int {
        var added = 0
        persistent.update { list ->
            val known = list.mapTo(HashSet()) { it.url }
            val fresh = incoming.filter { known.add(it.url) }
            added = fresh.size
            list + fresh
        }
        return added
    }

    suspend fun flush() = persistent.flush()
}

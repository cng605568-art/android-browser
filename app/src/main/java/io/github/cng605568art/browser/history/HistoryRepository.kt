// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.history

import android.content.ContentValues
import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.cng605568art.browser.core.UserMessages
import io.github.cng605568art.browser.core.Urls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One visited page: its latest title, when it was last visited and how often. */
data class HistoryEntry(
    val url: String,
    val title: String,
    val lastVisited: Long,
    val visitCount: Int,
)

/**
 * Browsing history in a small SQLite database (Android's built-in SQLite, no extra library).
 * Only top-level http(s) pages from normal tabs are recorded; private tabs never reach it.
 * All database work runs on one background thread, in order.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryRepository(context: Context, private val scope: CoroutineScope, private val messages: UserMessages) {

    private val helper = Helper(context)
    private val io = Dispatchers.IO.limitedParallelism(1)

    private val mutableVersion = MutableStateFlow(0L)

    /** Changes whenever history changes, so screens know to reload. */
    val version: StateFlow<Long> = mutableVersion.asStateFlow()

    init {
        scope.launch(io) { write("tidy up history") { db -> prune(db) } }
    }

    fun recordVisit(url: String, title: String?) {
        if (!Urls.isWeb(url)) return
        val now = System.currentTimeMillis()
        scope.launch(io) {
            write("save a history entry") { db ->
                db.beginTransaction()
                try {
                    val updated = db.compileStatement(
                        "UPDATE visits SET visit_count = visit_count + 1, last_visited = ?, " +
                            "title = CASE WHEN ? = '' THEN title ELSE ? END WHERE url = ?",
                    ).use { statement ->
                        statement.bindLong(1, now)
                        statement.bindString(2, title.orEmpty())
                        statement.bindString(3, title.orEmpty())
                        statement.bindString(4, url)
                        statement.executeUpdateDelete()
                    }
                    if (updated == 0) {
                        val values = ContentValues().apply {
                            put("url", url)
                            put("title", title.orEmpty())
                            put("last_visited", now)
                            put("visit_count", 1)
                        }
                        db.insertOrThrow("visits", null, values)
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    fun updateTitle(url: String, title: String) {
        if (!Urls.isWeb(url) || title.isBlank()) return
        scope.launch(io) {
            write("update a history title") { db ->
                val values = ContentValues().apply { put("title", title) }
                db.update("visits", values, "url = ?", arrayOf(url))
            }
        }
    }

    /** Which of these URLs were visited before, for :visited link colours. */
    suspend fun visited(urls: List<String>): BooleanArray = withContext(io) {
        val found = HashSet<String>()
        read("check visited links", Unit) { db ->
            urls.distinct().chunked(MAX_SQL_ARGUMENTS).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                db.rawQuery("SELECT url FROM visits WHERE url IN ($placeholders)", chunk.toTypedArray()).use { cursor ->
                    while (cursor.moveToNext()) found += cursor.getString(0)
                }
            }
        }
        BooleanArray(urls.size) { urls[it] in found }
    }

    /** Most recent first, optionally filtered by title or address. */
    suspend fun page(query: String, limit: Int): List<HistoryEntry> = withContext(io) {
        read("read history", emptyList()) { db ->
            val text = query.trim()
            val where: String? = if (text.isEmpty()) null else "url LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\'"
            val args: Array<String>? = if (text.isEmpty()) null else likePattern(text).let { arrayOf(it, it) }
            db.query("visits", COLUMNS, where, args, null, null, "last_visited DESC", limit.toString()).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.toEntry()) }
            }
        }
    }

    /**
     * Address bar suggestions: pages whose address or title contains the text, ranked so that
     * often and recently visited pages, and sites whose name starts with the text, come first.
     */
    suspend fun suggest(query: String, limit: Int): List<HistoryEntry> = withContext(io) {
        val text = query.trim().lowercase()
        if (text.isEmpty()) return@withContext emptyList()
        val candidates = read("search history", emptyList()) { db ->
            val pattern = likePattern(text)
            db.query(
                "visits", COLUMNS, "url LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\'", arrayOf(pattern, pattern),
                null, null, "last_visited DESC", SUGGESTION_CANDIDATES.toString(),
            ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toEntry()) } }
        }
        val now = System.currentTimeMillis()
        candidates.sortedByDescending { entry ->
            val ageDays = (now - entry.lastVisited) / DAY_MS
            val recency = when {
                ageDays < 1 -> 4.0
                ageDays < 7 -> 2.0
                ageDays < 30 -> 1.0
                else -> 0.3
            }
            val siteMatch = if (Urls.siteKey(entry.url)?.startsWith(text) == true) 6.0 else 0.0
            minOf(entry.visitCount, 50) * recency + siteMatch
        }.take(limit)
    }

    fun delete(url: String) {
        scope.launch(io) { write("delete a history entry") { db -> db.delete("visits", "url = ?", arrayOf(url)) } }
    }

    /** Deletes pages last visited at or after [sinceMillis]; 0 deletes everything. */
    fun deleteSince(sinceMillis: Long) {
        scope.launch(io) {
            write("clear history") { db -> db.delete("visits", "last_visited >= ?", arrayOf(sinceMillis.toString())) }
        }
    }

    private fun prune(db: SQLiteDatabase) {
        db.execSQL(
            "DELETE FROM visits WHERE id NOT IN (SELECT id FROM visits ORDER BY last_visited DESC LIMIT $MAX_ENTRIES)",
        )
    }

    private suspend fun write(action: String, block: (SQLiteDatabase) -> Unit) {
        try {
            block(helper.writableDatabase)
            mutableVersion.update { it + 1 }
        } catch (e: SQLException) {
            report(action, e)
        }
    }

    private suspend fun <T> read(action: String, fallback: T, block: (SQLiteDatabase) -> T): T =
        try {
            block(helper.readableDatabase)
        } catch (e: SQLException) {
            report(action, e)
            fallback
        }

    private suspend fun report(action: String, error: SQLException) {
        withContext(Dispatchers.Main) {
            messages.show("Couldn't $action: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun android.database.Cursor.toEntry() = HistoryEntry(
        url = getString(0),
        title = getString(1),
        lastVisited = getLong(2),
        visitCount = getInt(3),
    )

    private fun likePattern(text: String): String =
        "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

    private class Helper(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE visits (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "url TEXT NOT NULL UNIQUE, " +
                    "title TEXT NOT NULL DEFAULT '', " +
                    "last_visited INTEGER NOT NULL, " +
                    "visit_count INTEGER NOT NULL DEFAULT 1)",
            )
            db.execSQL("CREATE INDEX visits_last_visited ON visits (last_visited)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Version 1 is the only schema so far. A future version adds its migration here
            // instead of reaching this error, which is reported to the user, not swallowed.
            throw SQLException("No migration from history database version $oldVersion to $newVersion")
        }

        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS visits")
            onCreate(db)
        }
    }

    private companion object {
        val COLUMNS = arrayOf("url", "title", "last_visited", "visit_count")
        const val MAX_ENTRIES = 20_000
        const val MAX_SQL_ARGUMENTS = 500
        const val SUGGESTION_CANDIDATES = 60
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

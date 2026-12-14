// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.backup

import android.text.Html
import android.text.TextUtils
import io.github.cng605568art.browser.bookmarks.Bookmark
import java.util.UUID

/**
 * The bookmarks.html format every desktop browser imports and exports
 * (`<!DOCTYPE NETSCAPE-Bookmark-file-1>`), with folders as nested `<DL>` lists.
 */
internal object NetscapeBookmarks {

    private val token = Regex("<\\s*(/?)\\s*(DL|H3|A)\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val hrefAttribute = Regex("\\bHREF\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val addDateAttribute = Regex("\\bADD_DATE\\s*=\\s*\"(\\d+)\"", RegexOption.IGNORE_CASE)

    fun write(bookmarks: List<Bookmark>): String {
        val root = Folder("")
        bookmarks.forEach { bookmark ->
            val folder = bookmark.folder.split('/').filter { it.isNotBlank() }
                .fold(root) { parent, name -> parent.children.getOrPut(name) { Folder(name) } }
            folder.bookmarks += bookmark
        }
        return buildString {
            appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
            appendLine("<!-- This is an automatically generated file. It will be read and overwritten. -->")
            appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
            appendLine("<TITLE>Bookmarks</TITLE>")
            appendLine("<H1>Bookmarks</H1>")
            writeFolder(root, indent = 0)
        }
    }

    private fun StringBuilder.writeFolder(folder: Folder, indent: Int) {
        val pad = "    ".repeat(indent)
        appendLine("$pad<DL><p>")
        folder.children.values.forEach { child ->
            appendLine("$pad    <DT><H3>${TextUtils.htmlEncode(child.name)}</H3>")
            writeFolder(child, indent + 1)
        }
        folder.bookmarks.forEach { bookmark ->
            val added = bookmark.addedAt / 1000
            appendLine(
                "$pad    <DT><A HREF=\"${TextUtils.htmlEncode(bookmark.url)}\" ADD_DATE=\"$added\">" +
                    "${TextUtils.htmlEncode(bookmark.title)}</A>",
            )
        }
        appendLine("$pad</DL><p>")
    }

    /** Reads every link with an http(s) address, keeping the folder path it was in. */
    fun parse(html: String): List<Bookmark> {
        val folderStack = ArrayDeque<String?>()
        var pendingFolder: String? = null
        val result = mutableListOf<Bookmark>()
        val now = System.currentTimeMillis()

        token.findAll(html).forEach { match ->
            val closing = match.groupValues[1] == "/"
            val tag = match.groupValues[2].uppercase()
            val attributes = match.groupValues[3]
            when {
                tag == "H3" && !closing -> pendingFolder = textAfter(html, match.range.last + 1)
                tag == "DL" && !closing -> {
                    folderStack.addLast(pendingFolder)
                    pendingFolder = null
                }
                tag == "DL" && closing -> folderStack.removeLastOrNull()
                tag == "A" && !closing -> {
                    val href = hrefAttribute.find(attributes)?.groupValues?.get(1)?.let(::decode)
                    if (href != null && (href.startsWith("https://") || href.startsWith("http://"))) {
                        val addedSeconds = addDateAttribute.find(attributes)?.groupValues?.get(1)?.toLongOrNull()
                        result += Bookmark(
                            id = UUID.randomUUID().toString(),
                            title = textAfter(html, match.range.last + 1).ifBlank { href },
                            url = href,
                            folder = folderStack.filterNotNull().filter { it.isNotBlank() }.joinToString("/"),
                            addedAt = addedSeconds?.times(1000) ?: now,
                        )
                    }
                }
            }
        }
        return result
    }

    private fun textAfter(html: String, start: Int): String {
        val end = html.indexOf('<', start).let { if (it < 0) html.length else it }
        return decode(html.substring(start, end)).trim()
    }

    private fun decode(text: String): String =
        Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString()

    private class Folder(val name: String) {
        val children = LinkedHashMap<String, Folder>()
        val bookmarks = mutableListOf<Bookmark>()
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.passwords

/**
 * Reads password exports from other browsers and password managers: Firefox
 * ("url","username","password",…), Chrome and Edge (name,url,username,password,note) and
 * Bitwarden (…,login_uri,login_username,login_password,…). Columns are found by name.
 */
object CsvLogins {

    class Result(val logins: List<LoginInput>, val skipped: Int)

    class FormatException(message: String) : Exception(message)

    private val urlColumns = listOf("url", "login_uri", "origin", "hostname", "website")
    private val usernameColumns = listOf("username", "login_username", "user", "login")
    private val passwordColumns = listOf("password", "login_password")

    /** @throws FormatException when the file has no url and password columns. */
    fun parse(text: String): Result {
        val rows = rows(text.removePrefix("﻿"))
        val header = rows.firstOrNull()?.map { it.trim().lowercase() } ?: throw FormatException("The file is empty.")
        val urlIndex = header.indexOfFirst { it in urlColumns }
        val usernameIndex = header.indexOfFirst { it in usernameColumns }
        val passwordIndex = header.indexOfFirst { it in passwordColumns }
        val realmIndex = header.indexOf("httprealm")
        val actionIndex = header.indexOf("formactionorigin")
        if (urlIndex < 0 || passwordIndex < 0) {
            throw FormatException("This doesn't look like a password export: it needs url and password columns.")
        }
        var skipped = 0
        val logins = rows.drop(1).filter { row -> row.any { it.isNotBlank() } }.mapNotNull { row ->
            val origin = row.getOrNull(urlIndex)?.let(LoginStore::originOf)
            val password = row.getOrNull(passwordIndex).orEmpty()
            if (origin == null || password.isEmpty()) {
                skipped++
                return@mapNotNull null
            }
            LoginInput(
                origin = origin,
                username = row.getOrNull(usernameIndex).orEmpty(),
                password = password,
                httpRealm = row.getOrNull(realmIndex)?.ifBlank { null },
                formActionOrigin = row.getOrNull(actionIndex)?.ifBlank { null },
            )
        }
        return Result(logins, skipped)
    }

    /** RFC 4180 CSV: quoted fields may contain commas, quotes ("") and line breaks. */
    private fun rows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val char = text[index]
            when {
                quoted && char == '"' && text.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                !quoted && char == ',' -> {
                    row.add(field.toString())
                    field.clear()
                }
                !quoted && (char == '\n' || char == '\r') -> {
                    if (char == '\r' && text.getOrNull(index + 1) == '\n') index++
                    row.add(field.toString())
                    field.clear()
                    rows.add(row)
                    row = mutableListOf()
                }
                else -> field.append(char)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }
}

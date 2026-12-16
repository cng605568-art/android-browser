// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.passwords

import android.content.Context
import android.net.Uri
import androidx.core.util.AtomicFile
import io.github.cng605568art.browser.core.AppJson
import io.github.cng605568art.browser.core.UserMessages
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
data class SavedLogin(
    val guid: String,
    /** scheme://host[:port] of the site, as Gecko reports it. */
    val origin: String,
    val formActionOrigin: String? = null,
    val httpRealm: String? = null,
    val username: String,
    val password: String,
    val created: Long,
    val passwordChanged: Long,
    val lastUsed: Long = 0,
    val timesUsed: Int = 0,
)

@Serializable
data class LoginVault(
    val logins: List<SavedLogin> = emptyList(),
    /** Origins the user chose "Never save" for. */
    val neverSave: Set<String> = emptySet(),
)

/** A login to add, from a save prompt, the Passwords screen or an imported file. */
data class LoginInput(
    val origin: String,
    val username: String,
    val password: String,
    val formActionOrigin: String? = null,
    val httpRealm: String? = null,
    val guid: String? = null,
)

/**
 * The saved passwords, kept in memory and in one encrypted file ([LoginCipher]). Nothing leaves
 * the device: the file is excluded from Google backup and from phone-to-phone transfer (the
 * Keystore key can't move, so a copied file couldn't be opened anyway).
 */
class LoginStore(context: Context, private val scope: CoroutineScope, private val messages: UserMessages) {

    private val file = File(context.filesDir, FILE_NAME)
    private val atomicFile = AtomicFile(file)
    private val writeLock = Mutex()

    private val state = MutableStateFlow<LoginVault?>(null)

    /** Null until the file has been decrypted at startup. */
    val vault: StateFlow<LoginVault?> = state.asStateFlow()

    init {
        scope.launch {
            state.value = withContext(Dispatchers.IO) { load() }
        }
    }

    suspend fun loaded(): LoginVault = state.filterNotNull().first()

    /** Logins for this site. Gecko narrows them down further by exact origin. */
    suspend fun forDomain(domain: String): List<SavedLogin> {
        val wanted = hostOf(domain) ?: return emptyList()
        return loaded().logins.filter { login ->
            val host = hostOf(login.origin) ?: return@filter false
            host == wanted || host.endsWith(".$wanted") || wanted.endsWith(".$host")
        }
    }

    fun isNeverSaved(origin: String): Boolean = state.value?.neverSave?.contains(origin) == true

    fun existing(origin: String, username: String): SavedLogin? =
        state.value?.logins?.firstOrNull { it.origin == origin && it.username == username }

    /** Adds a login, or updates the one with the same guid, or the same site and username. */
    fun save(input: LoginInput) = change { vault -> withSaved(vault, input, System.currentTimeMillis()) }

    /** Imports logins in one write; returns how many were added and how many changed an existing one. */
    suspend fun import(inputs: List<LoginInput>): Pair<Int, Int> {
        val before = loaded().logins
        var added = 0
        var updated = 0
        inputs.distinctBy { it.origin to it.username }.forEach { input ->
            val existing = before.firstOrNull { it.origin == input.origin && it.username == input.username }
            when {
                existing == null -> added++
                existing.password != input.password -> updated++
            }
        }
        val now = System.currentTimeMillis()
        change { vault -> inputs.fold(vault) { current, input -> withSaved(current, input.copy(guid = null), now) } }
        return added to updated
    }

    private fun withSaved(vault: LoginVault, input: LoginInput, now: Long): LoginVault {
        val match = vault.logins.firstOrNull { input.guid != null && it.guid == input.guid }
            ?: vault.logins.firstOrNull { it.origin == input.origin && it.username == input.username }
        val logins = if (match != null) {
            vault.logins.map { login ->
                if (login.guid != match.guid) {
                    login
                } else {
                    login.copy(
                        origin = input.origin,
                        username = input.username,
                        password = input.password,
                        formActionOrigin = input.formActionOrigin ?: login.formActionOrigin,
                        httpRealm = input.httpRealm ?: login.httpRealm,
                        passwordChanged = if (input.password != login.password) now else login.passwordChanged,
                    )
                }
            }
        } else {
            vault.logins + SavedLogin(
                guid = input.guid ?: UUID.randomUUID().toString(),
                origin = input.origin,
                formActionOrigin = input.formActionOrigin,
                httpRealm = input.httpRealm,
                username = input.username,
                password = input.password,
                created = now,
                passwordChanged = now,
            )
        }
        return vault.copy(logins = logins, neverSave = vault.neverSave - input.origin)
    }

    fun markUsed(guid: String?) {
        if (guid == null) return
        change { vault ->
            val now = System.currentTimeMillis()
            vault.copy(logins = vault.logins.map { if (it.guid == guid) it.copy(lastUsed = now, timesUsed = it.timesUsed + 1) else it })
        }
    }

    fun delete(guid: String) = change { vault -> vault.copy(logins = vault.logins.filterNot { it.guid == guid }) }

    fun neverSave(origin: String) = change { vault -> vault.copy(neverSave = vault.neverSave + origin) }

    fun allowSaving(origin: String) = change { vault -> vault.copy(neverSave = vault.neverSave - origin) }

    private fun change(transform: (LoginVault) -> LoginVault) {
        scope.launch {
            loaded()
            state.update { current -> current?.let(transform) }
            val snapshot = state.value ?: return@launch
            writeLock.withLock { withContext(Dispatchers.IO) { write(snapshot) } }
        }
    }

    private fun load(): LoginVault {
        val bytes = try {
            atomicFile.readFully()
        } catch (missing: FileNotFoundException) {
            return LoginVault()
        } catch (e: IOException) {
            return unreadable(e)
        }
        return try {
            AppJson.decodeFromString(LoginVault.serializer(), LoginCipher.decrypt(bytes).decodeToString())
        } catch (e: GeneralSecurityException) {
            unreadable(e)
        } catch (e: SerializationException) {
            unreadable(e)
        } catch (e: IllegalArgumentException) {
            unreadable(e)
        }
    }

    /** Keeps the unreadable file aside instead of overwriting it, and starts with no passwords. */
    private fun unreadable(error: Exception): LoginVault {
        val detail = error.message ?: error.javaClass.simpleName
        val copy = File(file.parentFile, "$FILE_NAME.unreadable-${System.currentTimeMillis()}")
        val kept = file.renameTo(copy)
        messages.show(
            if (kept) {
                "Saved passwords couldn't be unlocked ($detail). The file was kept as ${copy.name}."
            } else {
                "Saved passwords couldn't be unlocked ($detail)."
            },
        )
        return LoginVault()
    }

    private fun write(vault: LoginVault) {
        val encrypted = try {
            LoginCipher.encrypt(AppJson.encodeToString(LoginVault.serializer(), vault).encodeToByteArray())
        } catch (e: GeneralSecurityException) {
            messages.show("Couldn't encrypt your saved passwords: ${e.message ?: e.javaClass.simpleName}")
            return
        } catch (e: IOException) {
            messages.show("Couldn't reach the Android Keystore: ${e.message ?: e.javaClass.simpleName}")
            return
        }
        val stream = try {
            atomicFile.startWrite()
        } catch (e: IOException) {
            messages.show("Couldn't save your passwords: ${e.message ?: e.javaClass.simpleName}")
            return
        }
        try {
            stream.write(encrypted)
            atomicFile.finishWrite(stream)
        } catch (e: IOException) {
            atomicFile.failWrite(stream)
            messages.show("Couldn't save your passwords: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    companion object {
        const val FILE_NAME = "logins.enc"

        /** Lower-case host of an origin ("https://www.example.com") or bare domain ("example.com"). */
        fun hostOf(originOrDomain: String): String? {
            val text = originOrDomain.trim()
            if (text.isEmpty()) return null
            val host = if (text.contains("://")) Uri.parse(text).host else text.substringBefore('/').substringBefore(':')
            return host?.lowercase()?.removePrefix("www.")?.ifEmpty { null }
        }

        /** scheme://host[:port] for a URL the user typed or imported, or null when it isn't a web address. */
        fun originOf(url: String): String? {
            val text = url.trim()
            val uri = Uri.parse(if (text.contains("://")) text else "https://$text")
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            if ((scheme != "http" && scheme != "https") || host.isNullOrEmpty()) return null
            return if (uri.port != -1) "$scheme://$host:${uri.port}" else "$scheme://$host"
        }
    }
}

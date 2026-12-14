// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.core

import androidx.core.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** A JSON document stored with AtomicFile, so a crash mid-write never leaves a torn file. */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
) {
    private val atomicFile = AtomicFile(file)

    /**
     * Returns null when nothing has been saved yet.
     * @throws IOException or [SerializationException] when the file exists but cannot be read.
     */
    fun read(): T? {
        val bytes = try {
            atomicFile.readFully()
        } catch (missing: FileNotFoundException) {
            return null
        }
        return AppJson.decodeFromString(serializer, bytes.decodeToString())
    }

    fun write(value: T) {
        file.parentFile?.mkdirs()
        val bytes = AppJson.encodeToString(serializer, value).encodeToByteArray()
        val stream = atomicFile.startWrite()
        try {
            stream.write(bytes)
            atomicFile.finishWrite(stream)
        } catch (e: IOException) {
            atomicFile.failWrite(stream)
            throw e
        }
    }

    /** Moves an unreadable file aside, so starting fresh never destroys the user's data. */
    fun quarantine(): File {
        val target = File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}")
        if (!file.renameTo(target)) {
            throw IOException("Could not move ${file.name} aside")
        }
        return target
    }
}

/**
 * A value kept in memory as a StateFlow and saved to disk shortly after every change.
 * Read and write failures are reported to the user instead of being ignored.
 */
@OptIn(FlowPreview::class)
class PersistentValue<T>(
    private val store: JsonFileStore<T>,
    scope: CoroutineScope,
    private val messages: UserMessages,
    private val label: String,
    default: () -> T,
) {
    private val state: MutableStateFlow<T>
    private val writeLock = Mutex()

    val value: StateFlow<T>

    init {
        val loaded = try {
            store.read()
        } catch (e: IOException) {
            recoverFromUnreadable(e)
        } catch (e: SerializationException) {
            recoverFromUnreadable(e)
        } catch (e: IllegalArgumentException) {
            recoverFromUnreadable(e)
        }
        state = MutableStateFlow(loaded ?: default())
        value = state.asStateFlow()

        scope.launch(Dispatchers.IO) {
            state.drop(1).debounce(SAVE_DELAY_MS).collect { save(it) }
        }
    }

    fun update(transform: (T) -> T) = state.update(transform)

    fun replace(newValue: T) {
        state.value = newValue
    }

    /** Writes the current value immediately, for example when the app goes to the background. */
    suspend fun flush() = save(state.value)

    private suspend fun save(current: T) {
        writeLock.withLock {
            try {
                store.write(current)
            } catch (e: IOException) {
                messages.show("Couldn't save $label: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun recoverFromUnreadable(error: Exception): T? {
        val detail = error.message ?: error.javaClass.simpleName
        try {
            val copy = store.quarantine()
            messages.show("Your $label file was unreadable ($detail). A copy was kept as ${copy.name}.")
        } catch (moveError: IOException) {
            messages.show("Your $label file was unreadable ($detail) and could not be backed up.")
        }
        return null
    }

    private companion object {
        const val SAVE_DELAY_MS = 300L
    }
}

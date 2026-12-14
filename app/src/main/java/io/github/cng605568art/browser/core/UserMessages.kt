// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** A short message for the snackbar, optionally with one action (Undo, Open, Switch). */
data class UserMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/**
 * Queue of messages shown to the user. Buffered so that messages raised while no screen is
 * visible (a download finishing in the background) are shown when the browser is opened.
 */
class UserMessages {
    private val channel = Channel<UserMessage>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val messages: Flow<UserMessage> = channel.receiveAsFlow()

    fun show(text: String) {
        channel.trySend(UserMessage(text))
    }

    fun show(message: UserMessage) {
        channel.trySend(message)
    }
}

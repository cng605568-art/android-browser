// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.core

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.GeckoResult

/**
 * Suspends until the GeckoResult completes. Must be called from the main thread, where
 * GeckoView delivers its callbacks.
 */
suspend fun <T> GeckoResult<T>.await(): T? = suspendCancellableCoroutine { continuation ->
    accept(
        { value -> if (continuation.isActive) continuation.resume(value) },
        { error ->
            if (continuation.isActive) {
                continuation.resumeWithException(
                    error ?: IllegalStateException("GeckoView reported a failure without details"),
                )
            }
        },
    )
}

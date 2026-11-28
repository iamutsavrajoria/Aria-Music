// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.ui.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

/**
 * A flow that survives upstream failures. On an error it emits [fallback] (so the screen shows "nothing" instead of stale or
 * missing data), waits (doubling from [initialDelayMs]) and collects the source again, so a transient database or network error
 * no longer freezes a list for the rest of the session. After [maxRetries] failures in a row, with no value in between,
 * it emits [fallback] once more and completes (a permanent failure must not spin). A value from the source resets the count.
 */
fun <T> Flow<T>.recovering(fallback: T, maxRetries: Int = 5, initialDelayMs: Long = 1_000L): Flow<T> {
    val source = this
    return flow {
        var failures = 0
        emitAll(
            source.onEach { failures = 0 }
                .retryWhen { cause, _ ->
                    if (cause is CancellationException || failures >= maxRetries) {
                        false
                    } else {
                        emit(fallback)
                        delay(initialDelayMs shl failures.coerceAtMost(10))
                        failures++
                        true
                    }
                }
                .catch { emit(fallback) },
        )
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.domain.util

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Throwable(CancellationException::class)
internal fun <T> Result<T>.rethrowCancellation(): Result<T> {
    val error = exceptionOrNull()
    if (error is CancellationException) throw error
    return this
}

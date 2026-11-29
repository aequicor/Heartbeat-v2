package io.github.aequicor.heartbeat.navigation.decompose

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** Allows the shell to wait for durable state before leaving or closing a feature. */
interface PendingFeatureChanges {

    @Throwable(CancellationException::class)
    suspend fun prepareToLeave(): Boolean
}

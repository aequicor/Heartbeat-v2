package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface CheckDataSource {

    @Throwable(CancellationException::class)
    suspend fun run(directory: String, command: String): Outcome

    data class Outcome(val exitCode: Int?, val diagnostic: String)
}

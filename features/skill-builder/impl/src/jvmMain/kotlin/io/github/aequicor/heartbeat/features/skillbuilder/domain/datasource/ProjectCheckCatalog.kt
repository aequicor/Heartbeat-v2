package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** Only the host maps a selection to an executable command, before the project can be edited. */
internal fun interface ProjectCheckCatalog {

    @Throwable(CancellationException::class)
    suspend fun discover(root: String): List<Option>

    data class Option(val id: String, val name: String, val scope: String, val command: String)
}

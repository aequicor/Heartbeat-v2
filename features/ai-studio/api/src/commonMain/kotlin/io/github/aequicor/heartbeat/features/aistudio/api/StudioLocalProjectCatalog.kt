package io.github.aequicor.heartbeat.features.aistudio.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface StudioLocalProjectCatalog {

    @Throwable(CancellationException::class)
    public suspend fun list(): Result<List<LocalProject>>

    @Throwable(CancellationException::class)
    public suspend fun directoryFor(projectId: String): Result<String>

    public data class LocalProject(public val id: String, public val title: String)
}

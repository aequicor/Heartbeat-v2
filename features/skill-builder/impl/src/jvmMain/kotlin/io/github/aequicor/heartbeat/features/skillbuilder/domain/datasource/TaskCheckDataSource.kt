package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** All paths are relative to a disposable copy. Only the host builds probe source and allocates output paths. */
internal interface TaskCheckDataSource {

    data class Probe(val name: String)

    data class Observation(val count: Int?, val image: String?)

    /** The planner only receives bounded setup excerpts from relevant test folders. */
    data class Fixtures(val methods: Map<String, List<String>>, val previews: Map<String, String>)

    @Throwable(CancellationException::class)
    suspend fun fixtures(directory: String): Fixtures

    @Throwable(CancellationException::class)
    suspend fun count(directory: String, check: TaskCheck): Int?

    @Throwable(CancellationException::class)
    suspend fun stage(directory: String, check: TaskCheck, original: String): Probe?

    @Throwable(CancellationException::class)
    suspend fun observe(directory: String, probe: Probe): Observation

    @Throwable(CancellationException::class)
    suspend fun screenshots(directory: String, target: ProjectCheckCatalog.Option): List<String>

    /** Optional illustration in the isolated copy. This probe supplies no score or assertion. */
    @Throwable(CancellationException::class)
    suspend fun stagePreview(
        directory: String,
        target: ProjectCheckCatalog.Option,
        changedFiles: List<String>,
    ): Probe?
}

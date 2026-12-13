package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.Throws as Throwable
import kotlinx.coroutines.CancellationException

/** Runs use the selected project. Only the undo journal and evidence live outside it. */
internal interface WorkspaceDataSource {

    data class Project(val path: String, val files: List<String>, val before: Map<String, String?>)

    @Throwable(CancellationException::class)
    suspend fun project(directory: String, index: Boolean, reviewed: Set<String> = setOf()): Project

    @Throwable(CancellationException::class)
    suspend fun fingerprint(path: String): String

    @Throwable(CancellationException::class)
    suspend fun temporary(): String

    @Throwable(CancellationException::class)
    suspend fun exclusive(
        folder: String,
        root: String,
        fingerprint: String,
        operation: String?,
        action: suspend () -> Unit,
    )

    @Throwable(CancellationException::class)
    suspend fun prepare(folder: String, root: String, fingerprint: String)

    @Throwable(CancellationException::class)
    suspend fun variant(folder: String, files: Map<String, String?>): Trial

    interface Trial {

        val directory: String

        @Throwable(CancellationException::class)
        suspend fun edited(paths: Set<String>)

        @Throwable(CancellationException::class)
        suspend fun capture(): ExecutionResult.Artifacts

        @Throwable(CancellationException::class)
        suspend fun preview(): ExecutionResult.Artifacts? = null
    }

    @Throwable(CancellationException::class)
    suspend fun validate(files: Map<String, String?>)

    @Throwable(CancellationException::class)
    suspend fun apply(
        folder: String,
        root: String,
        fingerprint: String,
        files: Map<String, String?>,
        reviewedBefore: Map<String, String?>,
    )

    @Throwable(CancellationException::class)
    suspend fun recover(folder: String, root: String, fingerprint: String, applied: Boolean)

    @Throwable(CancellationException::class)
    suspend fun clean(folder: String)
}

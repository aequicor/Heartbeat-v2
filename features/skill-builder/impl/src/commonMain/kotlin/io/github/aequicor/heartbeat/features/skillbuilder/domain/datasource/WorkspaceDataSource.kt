package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.Throws as Throwable
import kotlinx.coroutines.CancellationException

/** Runs use the selected project. Only the undo journal and evidence live outside it. */
@Suppress("TooManyFunctions") // One contract owns project snapshots, trials, recovery and apply.
internal interface WorkspaceDataSource {

    data class Project(val path: String, val files: List<String>, val before: Map<String, String?>)

    @Throwable(CancellationException::class)
    suspend fun project(directory: String, index: Boolean, reviewed: Set<String> = setOf()): Project

    @Throwable(CancellationException::class)
    suspend fun fingerprint(path: String): String

    /**
     * Creates a private working folder. When [root] is supplied, the folder is placed outside that
     * project so the undo journal cannot be observed or modified by the tested agent.
     */
    @Throwable(CancellationException::class)
    suspend fun temporary(root: String? = null): String

    /** In-memory preimages of project JSON, used to keep authoring output out of the tree. */
    @Throwable(CancellationException::class)
    suspend fun captureJson(root: String): JsonSnapshot

    /** Restores JSON changed or created by an authoring agent without copying the whole project. */
    @Throwable(CancellationException::class)
    suspend fun restoreJson(root: String, snapshot: JsonSnapshot)

    data class JsonSnapshot(val files: Map<String, ByteArray>, val paths: Set<String>)

    @Throwable(CancellationException::class)
    suspend fun exclusive(
        folder: String,
        root: String,
        fingerprint: String,
        operation: String?,
        action: suspend () -> Unit,
    )

    @Throwable(CancellationException::class)
    suspend fun prepare(
        folder: String,
        root: String,
        fingerprint: String,
        transactional: Boolean = false,
        keep: Boolean = false,
    )

    @Throwable(CancellationException::class)
    suspend fun variant(folder: String, files: Map<String, String?>): Trial

    /** Reopens a stopped trial so its captured tree can be evaluated. */
    @Throwable(CancellationException::class)
    suspend fun resume(folder: String, root: String, files: Map<String, String?>): Trial

    interface Trial {

        val directory: String

        @Throwable(CancellationException::class)
        suspend fun edited(paths: Set<String>)

        @Throwable(CancellationException::class)
        suspend fun capture(): ExecutionResult.Artifacts

        /** Captures the whole tree, including changes the journal cannot attribute. */
        @Throwable(CancellationException::class)
        suspend fun captureAll(): ExecutionResult.Artifacts

        /** Marks this trial for a whole-tree restore after evaluation. */
        @Throwable(CancellationException::class)
        suspend fun markRestore()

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

    /** Restores the baseline even when the journal cannot prove ownership anymore. */
    @Throwable(CancellationException::class)
    suspend fun forceRecover(folder: String, root: String, fingerprint: String)

    @Throwable(CancellationException::class)
    suspend fun clean(folder: String)
}

package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot.Worktree
import kotlin.Throws as Throwable
import kotlinx.coroutines.CancellationException

/** Each execution receives its own view. Explicit keep/apply operations use the checkout. */
@Suppress("TooManyFunctions") // One contract owns project snapshots, trials, recovery and apply.
internal interface WorkspaceDataSource {

    /** Reopen only a verified series checkout. Recreate a removed clean checkout at its pinned commit. */
    @Throwable(CancellationException::class)
    suspend fun openWorktree(project: String, saved: Worktree? = null, recreate: Boolean = true): Worktree =
        error("Запуск в worktree недоступен.")

    /** False means that the folder must be retained and its location shown to the user. */
    @Throwable(CancellationException::class)
    suspend fun removeWorktree(tree: Worktree): Boolean = false

    data class Project(val path: String, val files: List<String>, val before: Map<String, String?>)

    @Throwable(CancellationException::class)
    suspend fun project(directory: String, index: Boolean, reviewed: Set<String> = setOf()): Project

    @Throwable(CancellationException::class)
    suspend fun fingerprint(path: String): String

    /** Old journals and in-place runs require a full digest. Isolated runs identify the source directory. */
    @Throwable(CancellationException::class)
    suspend fun executionFingerprint(path: String, previous: String? = null): String = fingerprint(path)

    /**
     * Creates a private working folder. When [root] is supplied, the folder is placed outside that
     * project so the undo journal cannot be observed or modified by the tested agent.
     */
    @Throwable(CancellationException::class)
    suspend fun temporary(root: String? = null): String

    /** An independent assistant session. Only a temporary directory for an unbound chat is cleaned. */
    @Throwable(CancellationException::class)
    suspend fun <T> dialog(root: String?, action: suspend (directory: String) -> T): T

    /** Drafts use a saved baseline. An empty draft is a private working folder. */
    @Throwable(CancellationException::class)
    suspend fun <T> isolated(
        root: String?,
        copyProject: Boolean,
        forDraft: Boolean = false,
        action: suspend (directory: String) -> T,
    ): T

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
    suspend fun variant(
        folder: String,
        files: Map<String, String?>,
        onPreparing: (String) -> Unit = {},
    ): Trial

    /** Reopens a stopped trial so its captured tree can be evaluated. */
    @Throwable(CancellationException::class)
    suspend fun resume(folder: String, root: String, files: Map<String, String?>): Trial

    @Throwable(CancellationException::class)
    suspend fun prepareReview(folder: String, path: String): String = fingerprint(path)

    @Throwable(CancellationException::class)
    suspend fun retryReview(folder: String, execution: String): Unit = error("Перенос недоступен.")

    @Throwable(CancellationException::class)
    suspend fun expose(
        folder: String,
        trial: Trial,
        result: ExecutionResult,
        files: Set<String>,
        baseline: String?,
        started: Long,
    ): Unit = error("Ручная проверка недоступна.")

    @Throwable(CancellationException::class)
    suspend fun inspect(folder: String, execution: String): Map<String, String> =
        error("Ручная проверка недоступна.")

    @Throwable(CancellationException::class)
    suspend fun withdraw(folder: String, execution: String, confirmed: Map<String, String>): Unit =
        error("Ручная проверка недоступна.")

    @Throwable(CancellationException::class)
    suspend fun replay(folder: String, execution: String, files: Map<String, String?>): Trial =
        error("Ручная проверка недоступна.")

    fun isExecutionView(directory: String): Boolean = false

    /** Scope each restored result to one assessment, including any follow-up in the same view. */
    @Throwable(CancellationException::class)
    suspend fun <T> withSavedTrial(
        folder: String,
        path: String,
        artifacts: ExecutionResult.Artifacts,
        files: Map<String, String?>,
        assess: suspend (Trial) -> T,
    ): T = error("Восстановление результата недоступно.")

    interface Trial {

        val directory: String
        val sourceDirectory: String get() = directory

        @Throwable(CancellationException::class)
        suspend fun edited(paths: Set<String>)

        /** Baseline fixture, never the executor's replacement. */
        @Throwable(CancellationException::class)
        suspend fun originalTest(path: String): String?

        /** Compare an active private copy with this trial, including its installed configuration. */
        @Throwable(CancellationException::class)
        suspend fun compareCopy(directory: String): ExecutionResult.Artifacts

        /** Host-only preimages of up to 32 changed source files in one leased, unmodified trial copy. */
        @Throwable(CancellationException::class)
        suspend fun repairSources(directory: String, paths: Set<String>): Map<String, String>? = null

        /** One attempt for 1–3 of the reviewed files. A rejected disposable copy must be discarded. */
        @Throwable(CancellationException::class)
        suspend fun repairCopy(
            directory: String,
            expected: Map<String, String>,
            replacements: Map<String, String>,
        ): ExecutionResult.Artifacts? = null

        @Throwable(CancellationException::class)
        suspend fun capture(): ExecutionResult.Artifacts

        /** Only isolated trials can distinguish disposable evaluator output from executable project files. */
        @Throwable(CancellationException::class)
        suspend fun captureAfterAssessment(original: ExecutionResult.Artifacts): ExecutionResult.Artifacts = capture()

        /** On restart only changes with intact edit receipts may stand in for a missing database patch. */
        @Throwable(CancellationException::class)
        suspend fun captureRecorded(): ExecutionResult.Artifacts

        /** Captures the whole tree, including changes the journal cannot attribute. */
        @Throwable(CancellationException::class)
        suspend fun captureAll(): ExecutionResult.Artifacts

        /** Marks this trial for a whole-tree restore after evaluation. */
        @Throwable(CancellationException::class)
        suspend fun markRestore()

        /** A refresh discovers unreported changes for display only. It never grants permission to undo them. */
        @Throwable(CancellationException::class)
        suspend fun preview(refresh: Boolean = true): ExecutionResult.Artifacts? = null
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

    /** Restore between independent trials even when the final tree is to be kept. */
    @Throwable(CancellationException::class)
    suspend fun recover(
        folder: String,
        root: String,
        fingerprint: String,
        applied: Boolean,
        intermediate: Boolean = false,
    )

    /** Restores the baseline even when the journal cannot prove ownership anymore. */
    @Throwable(CancellationException::class)
    suspend fun forceRecover(folder: String, root: String, fingerprint: String)

    @Throwable(CancellationException::class)
    suspend fun clean(folder: String)
}

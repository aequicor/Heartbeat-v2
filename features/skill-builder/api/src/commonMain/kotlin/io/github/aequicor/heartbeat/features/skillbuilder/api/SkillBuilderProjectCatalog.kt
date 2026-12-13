package io.github.aequicor.heartbeat.features.skillbuilder.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** Projects explicitly opened in the skill builder, independent of chat workspaces. */
public interface SkillBuilderProjectCatalog {

    public data class Project(
        public val id: String,
        public val name: String,
        public val path: String,
        public val archived: Boolean,
    )

    public sealed interface Outcome {

        public data class Opened(public val id: String) : Outcome
        public data class NameConflict(public val name: String) : Outcome
        public data object InvalidDirectory : Outcome
        public data object InvalidName : Outcome
    }

    @Throwable(CancellationException::class)
    public suspend fun list(): Result<List<Project>>

    @Throwable(CancellationException::class)
    public suspend fun open(directory: String, name: String? = null): Result<Outcome>

    @Throwable(CancellationException::class)
    public suspend fun directoryFor(id: String): Result<String>

    @Throwable(CancellationException::class)
    public suspend fun rename(id: String, name: String): Result<Unit>

    @Throwable(CancellationException::class)
    public suspend fun archive(id: String): Result<Unit>

    @Throwable(CancellationException::class)
    public suspend fun restore(id: String): Result<Unit>

    /** Deletes only local catalogue records and their experiments, never files in the project directory. */
    @Throwable(CancellationException::class)
    public suspend fun delete(id: String): Result<Unit>
}

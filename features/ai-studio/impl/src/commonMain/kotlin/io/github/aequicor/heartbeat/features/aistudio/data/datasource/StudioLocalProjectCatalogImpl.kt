package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.ContributesBinding
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog
import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog.LocalProject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.PageCursor
import io.github.aequicor.heartbeat.features.aistudio.domain.model.Project
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectStatus
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@ContributesBinding(AppScope::class)
public class StudioLocalProjectCatalogImpl internal constructor(
    private val projects: ProjectDataSource,
) : StudioLocalProjectCatalog {

    @Throwable(CancellationException::class)
    override suspend fun list(): Result<List<LocalProject>> = projectResult {
        val local = mutableListOf<LocalProject>()
        var cursor: PageCursor<ProjectId>? = null
        do {
            val page = projects.list(ProjectStatus.ACTIVE, 100, cursor)
            for (project in page.items) {
                if (project.absoluteDirectory() != null) {
                    local.add(LocalProject(project.id.value.toString(), project.title))
                }
            }
            cursor = page.nextCursor
        } while (cursor != null)
        local
    }

    @Throwable(CancellationException::class)
    override suspend fun directoryFor(projectId: String): Result<String> = projectResult {
        val project = projects.findById(ProjectId.parse(projectId))
        requireNotNull(project?.absoluteDirectory()) { "У проекта нет доступного локального каталога" }
    }

    private fun Project.absoluteDirectory(): String? =
        (this as? Project.WithDirectory)?.workingDirectory
            ?.takeIf { status == ProjectStatus.ACTIVE && it.isAbsolute }
            ?.toString()

    @Throwable(CancellationException::class)
    private suspend fun <T> projectResult(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
}

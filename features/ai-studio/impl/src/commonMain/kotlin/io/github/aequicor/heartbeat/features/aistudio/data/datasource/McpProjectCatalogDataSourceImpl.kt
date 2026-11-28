package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.ContributesBinding
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ProjectDao
import io.github.aequicor.heartbeat.features.aistudio.data.exception.DaoException
import io.github.aequicor.heartbeat.features.aistudio.data.model.DaoPageCursor
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectCatalog
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

@ContributesBinding(AppScope::class)
public class McpProjectCatalogDataSourceImpl internal constructor(
    private val projects: ProjectDao,
) : McpProjectCatalog {

    @Throwable(CancellationException::class)
    override suspend fun activeProjects(): Result<List<McpProjectCatalog.Project>> = try {
        val result = linkedMapOf<String, McpProjectCatalog.Project>()
        var cursor: DaoPageCursor? = null
        do {
            val page = projects.select("ACTIVE", 100, cursor)
            for (project in page.items) {
                if (project.id != Uuid.NIL.toString()) {
                    result[project.id] = McpProjectCatalog.Project(project.id, project.title)
                }
            }
            cursor = page.nextCursor
        } while (cursor != null)
        Result.success(result.values.toList())
    } catch (failure: DaoException) {
        Result.failure(failure)
    }
}

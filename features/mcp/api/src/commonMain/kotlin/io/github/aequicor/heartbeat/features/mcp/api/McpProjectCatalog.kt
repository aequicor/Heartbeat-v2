package io.github.aequicor.heartbeat.features.mcp.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface McpProjectCatalog {

    @Throwable(CancellationException::class)
    public suspend fun activeProjects(): Result<List<Project>>

    public class Project(public val id: String, public val title: String)
}

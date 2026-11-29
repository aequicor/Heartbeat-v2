package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectCreationResult
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectDirectory
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpServer

internal interface SessionBootstrapInteractor {

    val mcpServers: StateFlow<Map<String, List<SessionMcpServer>>>

    val configuredMcpChanges: Flow<Unit>

    @Throwable(CancellationException::class)
    suspend fun configuredMcpServers(engineId: String): Result<List<SessionMcpServer>>

    @Throwable(CancellationException::class)
    suspend fun withDraft(projectId: ProjectId, use: suspend (ChatCreationDraft) -> Unit): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun withChatConfigurationDraft(sessionId: String, use: suspend (ChatCreationDraft) -> Unit): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun registerProject(directory: ProjectDirectory, name: String? = null): Result<ProjectCreationResult>
}

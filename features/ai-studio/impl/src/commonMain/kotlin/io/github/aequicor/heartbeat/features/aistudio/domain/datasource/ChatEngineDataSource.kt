package io.github.aequicor.heartbeat.features.aistudio.domain.datasource

import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions
import io.github.aequicor.heartbeat.features.aistudio.domain.model.PreparedChatSession
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpServer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAgentSettings
import kotlin.coroutines.cancellation.CancellationException
import kotlin.Throws as Throwable

internal interface ChatEngineDataSource {

    @Throwable(Exception::class, CancellationException::class)
    suspend fun selectSecurityMode(
        chatId: String, value: String?, directory: String?,
        expectedSessionId: String? = null, expectedKey: AcpSettingKey? = null,
    )

    @Throwable(Exception::class, CancellationException::class)
    suspend fun setAgentSetting(
        chatId: String, sessionId: String, key: AcpSettingKey, value: SessionSettings.Value, directory: String?,
    )

    fun observeAgentSettings(chatId: String, directory: String?): Flow<ChatAgentSettings?>

    val engines: Flow<List<ChatEngineOptions.Choice>>

    val mcpServers: StateFlow<Map<String, List<SessionMcpServer>>>

    val configuredMcpChanges: Flow<Unit>

    @Throwable(Exception::class, CancellationException::class)
    suspend fun configuredMcpServers(engineId: String): List<SessionMcpServer>

    @Throwable(Exception::class, CancellationException::class)
    suspend fun open(projectId: ProjectId, engineId: String, directory: String?): PreparedChatSession

    @Throwable(Exception::class, CancellationException::class)
    suspend fun bind(chatSessionId: String, session: PreparedChatSession): Boolean

    @Throwable(Exception::class, CancellationException::class)
    suspend fun rebind(chatSessionId: String, session: PreparedChatSession): Boolean

    @Throwable(Exception::class, CancellationException::class)
    suspend fun resume(
        chatSessionId: String,
        engineId: String,
        sessionId: String,
        directory: String?,
        applyEngineSettings: Boolean = false,
    ): ChatEngineConversationDataSource
}

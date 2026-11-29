package io.github.aequicor.heartbeat.features.aistudio.domain.model

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.cancellation.CancellationException
import kotlin.Throws as Throwable

internal interface PreparedChatSession {

    val projectId: ProjectId
    val engineId: String
    val sessionId: String
    val isAvailable: Boolean
    val settings: ChatEngineOptions
    val settingsUpdates: Flow<ChatEngineOptions>
    val settingsPreparation: SessionSettingsPreparation

    @Throwable(Exception::class, CancellationException::class)
    suspend fun setAgentSetting(key: AcpSettingKey, value: SessionSettings.Value)

    @Throwable(CancellationException::class)
    suspend fun trackContextUsage(chatSessionId: String)

    @Throwable(Exception::class, CancellationException::class)
    suspend fun select(selector: String, value: String): ChatEngineOptions

    @Throwable(Exception::class, CancellationException::class)
    suspend fun close()
}

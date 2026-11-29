package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatDraftState
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionBootstrapResult
import kotlinx.coroutines.flow.StateFlow
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface ChatCreationDraft {

    val state: StateFlow<ChatDraftState>

    @Throwable(CancellationException::class)
    suspend fun chooseEngine(id: String): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun chooseSecurityMode(
        value: String?, expectedSessionId: String? = null, expectedKey: AcpSettingKey? = null,
    ): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun setAgentSetting(sessionId: String, key: AcpSettingKey, value: SessionSettings.Value): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun chooseModel(id: String): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun applyReasoning(id: String): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun apply(): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun discardChanges(): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun retry(): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun create(prompt: String, firstAttachmentName: String? = null): Result<SessionBootstrapResult>
}

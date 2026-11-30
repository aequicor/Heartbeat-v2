package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAgentSettings
import io.github.aequicor.heartbeat.features.aistudio.domain.model.BackgroundChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatConfiguration
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface ChatTurnInteractor {

    @Throwable(CancellationException::class)
    suspend fun send(
        sessionId: String,
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>,
        expectedDraftRevision: String,
        messageBody: ChatMessageBody? = null,
        cancellationRequested: () -> Boolean,
        update: suspend (ChatTurn) -> Unit,
    ): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun retry(
        sessionId: String,
        messageId: String,
        expectedFailedRevisionId: Long,
        cancellationRequested: () -> Boolean,
        update: suspend (ChatTurn) -> Unit,
    ): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun retryEdited(
        draft: MessageEditDraft,
        cancellationRequested: () -> Boolean,
        update: suspend (ChatTurn) -> Unit,
    ): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun selectSecurityMode(sessionId: String, value: String?): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun selectSecurityMode(
        chatId: String, value: String?, expectedSessionId: String?, expectedKey: AcpSettingKey?,
    ): Result<Unit> = selectSecurityMode(chatId, value)

    @Throwable(CancellationException::class)
    suspend fun setAgentSetting(
        chatId: String, sessionId: String, key: AcpSettingKey, value: SessionSettings.Value,
    ): Result<Unit> = Result.failure(UnsupportedOperationException())

    @Throwable(CancellationException::class)
    suspend fun observeAgentSettings(chatId: String, onUpdate: suspend (ChatAgentSettings?) -> Unit): Result<Unit> =
        Result.success(Unit)

    @Throwable(CancellationException::class)
    suspend fun observeBackground(sessionId: String, update: suspend (BackgroundChatTurn) -> Unit): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun cancel(sessionId: String): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun applyConfiguration(sessionId: String, configuration: ChatConfiguration): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun answerPermission(sessionId: String, requestId: String, optionId: String): Result<Unit>

    /** Rejects a single pending permission without cancelling the turn (agent keeps working). */
    @Throwable(CancellationException::class)
    suspend fun cancelPermission(sessionId: String, requestId: String): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun answerQuestionnaire(sessionId: String, requestId: String, answer: QuestionnaireAnswer): Result<Unit>
}

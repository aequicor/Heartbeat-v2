package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.SessionsDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionId
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class RestartEngineSessionUseCaseImpl(
    private val conversations: ChatConversationDataSource,
    private val engines: ChatEngineDataSource,
    private val sessions: SessionsDataSource,
    private val projects: ProjectDataSource,
) : RestartEngineSessionUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(
        sessionId: String,
        stale: ChatEngineConversationDataSource,
    ): Result<ChatEngineConversationDataSource> = runCatching {
        val chat = conversations.find(sessionId)
            ?: throw ChatTurnException("Чат не найден или перемещён в архив")
        if (chat.contextStale) throw ChatTurnException("Контекст чата требует восстановления")
        val configuration = chat.configuration ?: throw ChatTurnException("Для чата не выбран движок")
        val projectId = sessions.findById(SessionId.parse(sessionId))?.projectId
            ?: throw ChatTurnException("Чат недоступен")
        val directory = chatDirectory(sessionId, sessions, projects)
        val opened = engines.open(projectId, configuration.engineId, directory)
        var bound = false
        try {
            applyChatConfiguration(
                configuration, { opened.settings }, { opened.settingsPreparation.manages(it) }, opened::select,
            )
            withContext(NonCancellable) {
                bound = engines.rebind(sessionId, opened)
                if (!bound) throw ChatTurnException("Сессия движка изменилась")
            }
        } catch (failure: Exception) {
            if (!bound) withContext(NonCancellable) {
                try {
                    opened.close()
                } catch (closeFailure: Exception) {
                    if (closeFailure !== failure) failure.addSuppressed(closeFailure)
                }
            }
            throw failure
        }
        withContext(NonCancellable) {
            try {
                stale.close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
        }
        engines.resume(sessionId, configuration.engineId, opened.sessionId, directory, applyEngineSettings = true)
    }.rethrowCancellation()
}

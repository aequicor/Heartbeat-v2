package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.SessionsDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatConfiguration
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions
import io.github.aequicor.heartbeat.features.aistudio.domain.model.Project
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionStatus
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class PrepareChatContextUseCaseImpl(
    private val conversations: ChatConversationDataSource,
    private val engines: ChatEngineDataSource,
    private val sessions: SessionsDataSource,
    private val projects: ProjectDataSource,
) : PrepareChatContextUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(sessionId: String): Result<ChatEngineConversationDataSource> = runCatching {
        val chat = conversations.find(sessionId)
            ?: throw ChatTurnException("Чат не найден или перемещён в архив")
        if (chat.contextStale) throw ChatTurnException("Контекст чата требует восстановления")
        val configuration = chat.configuration ?: throw ChatTurnException("Для чата не выбран движок")
        val directory = chatDirectory(sessionId, sessions, projects)
        val engineSessionId = chat.engineSessionId
            ?: return@runCatching openEngineSession(sessionId, configuration, directory)
        val conversation = engines.resume(
            sessionId, configuration.engineId, engineSessionId, directory, applyEngineSettings = true,
        )
        if (conversation.settingsPreparation?.readFailure != null) return@runCatching conversation
        val settings = conversation.settings
        val previous = ChatConfiguration(configuration.engineId, settings.model?.current, settings.reasoning?.current)
        try {
            conversation.applyConfiguration(configuration)
        } catch (failure: Exception) {
            withContext(NonCancellable) { conversation.rollbackConfiguration(previous, failure) }
            throw failure
        }
        conversation
    }.rethrowCancellation()

    private suspend fun openEngineSession(
        chatId: String,
        configuration: ChatConfiguration,
        directory: String?,
    ): ChatEngineConversationDataSource {
        val projectId = sessions.findById(SessionId.parse(chatId))?.projectId
            ?: throw ChatTurnException("Чат недоступен")
        val opened = engines.open(projectId, configuration.engineId, directory)
        var bound = false
        try {
            applyChatConfiguration(
                configuration, { opened.settings }, { opened.settingsPreparation.manages(it) }, opened::select,
            )
            withContext(NonCancellable) {
                bound = engines.bind(chatId, opened)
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
        return engines.resume(chatId, configuration.engineId, opened.sessionId, directory)
    }
}

internal suspend fun ChatEngineConversationDataSource.rollbackConfiguration(
    previous: ChatConfiguration,
    failure: Exception,
): Boolean = try {
    applyConfiguration(previous)
    true
} catch (rollbackFailure: Exception) {
    if (rollbackFailure !== failure) failure.addSuppressed(rollbackFailure)
    false
}

internal suspend fun chatDirectory(
    sessionId: String,
    sessions: SessionsDataSource,
    projects: ProjectDataSource,
): String? {
    val session = sessions.findById(SessionId.parse(sessionId))
        ?.takeIf { it.status == SessionStatus.ACTIVE } ?: throw ChatTurnException("Чат недоступен")
    return when (val project = projects.findById(session.projectId)) {
        is Project.WithDirectory -> project.workingDirectory?.toString()
            ?: throw ChatTurnException("Рабочая папка недоступна движку")
        is Project.WithoutDirectory -> null
        null -> throw ChatTurnException("Проект недоступен")
    }
}

internal suspend fun ChatEngineConversationDataSource.applyConfiguration(
    configuration: ChatConfiguration,
) {
    applyChatConfiguration(configuration, { settings }, { settingsPreparation?.manages(it) == true }, ::select)
}

internal suspend fun applyChatConfiguration(
    configuration: ChatConfiguration,
    settings: () -> ChatEngineOptions,
    manages: (String) -> Boolean,
    select: suspend (String, String) -> ChatEngineOptions,
) {
    restoreOption(settings().model, configuration.model, manages, select)
    restoreOption(settings().reasoning, configuration.reasoning, manages, select)
    val actual = settings()
    val modelMatches = actual.model?.let { manages(it.id) } == true || actual.model?.current == configuration.model
    val reasoningMatches = actual.reasoning?.let { manages(it.id) } == true ||
        configuration.reasoning == null || actual.reasoning?.current == configuration.reasoning
    if (!modelMatches || !reasoningMatches) {
        throw ChatTurnException("Движок отклонил настройки чата")
    }
}

private suspend fun restoreOption(
    selector: ChatEngineOptions.Selector?,
    value: String?,
    manages: (String) -> Boolean,
    select: suspend (String, String) -> ChatEngineOptions,
) {
    if (value == null) return
    if (selector != null && manages(selector.id)) return
    if (selector?.current == value && selector.currentConfirmed) return
    if (selector == null || selector.choices.none { it.id == value }) {
        throw ChatTurnException("Сохранённый параметр чата больше недоступен")
    }
    val applied = select(selector.id, value)
    if (listOfNotNull(applied.model, applied.reasoning).none { it.id == selector.id && it.current == value }) {
        throw ChatTurnException("Движок отклонил сохранённый параметр чата")
    }
}

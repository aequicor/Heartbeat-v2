package io.github.aequicor.heartbeat.features.skillbuilder.data.recovery

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.SendPrompt
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.configureProfile
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.supportsProjectWrite
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.verifyTurnSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.isProviderConnectionError
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.isProviderTurnFailure
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.isRetryableProviderError
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.io.IOException
import kotlin.uuid.Uuid
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private val BackoffSeconds = listOf(1, 2, 4, 8, 15, 30)
private const val MillisPerSecond = 1_000L
private const val ReasonLimit = 240
private const val ContinueTask = "Connection lost. Resume the previous task from the last confirmed step. " +
    "Check the current state first. Do not repeat completed actions. " +
    "Return the complete final answer in the original format."
private const val StoppedTool = "A tool call exceeded the time limit allowed for it and was stopped. The session " +
    "continues. Check the current state first: whether that command finished or left a background job, " +
    "and which files changed. Do not repeat completed actions. Give long commands a timeout or run them " +
    "in the background and read their output later. Continue the task and return the complete final " +
    "answer in the original format."
private val TemporaryFailure = Regex(
    """(?i)\b(408|429|500|502|503|504|ECONNRESET|ECONNREFUSED|ETIMEDOUT|EAI_AGAIN|ENETUNREACH)\b|""" +
        """timed? ?out|temporar(il)?y|network (error|unreachable)|fetch failed|rate limit|too many requests|""" +
        """socket (closed|timeout)|server overloaded|upstream connect error|stream (closed|disconnected)|""" +
        """connection (reset|refused|closed|lost|aborted|error)|socket hang up|broken pipe|disconnected|""" +
        """service unavailable|bad gateway|internal server error|временн[оа]|обрыв связи|сброс соединения""",
)

@Suppress("TooManyFunctions") // One bounded recovery budget per logical request, even if the peer keeps flapping.
internal class AgentTurnRecovery(
    initial: SendPrompt,
    private val log: (String) -> Unit,
) {

    private var request = initial
    private var attempts = 0
    private var uncertainDelivery = false

    private val id: String get() = checkNotNull(request.turnId)

    fun ended(state: SessionState): Boolean =
        state.turn?.let { it.id == id && it.status != SessionTurn.Status.Running } == true

    /** The operator approved another access mode; continuation and recovery follow it. */
    fun adopt(settings: SessionSettings) {
        request = request.copy(validatedSettings = settings)
    }

    fun needed(state: SessionState): Boolean {
        val turn = state.turn
        if (turn?.id == id && turn.status == SessionTurn.Status.Completed) return false
        check(state.status != SessionStatus.Closed) { "Сессия агента закрыта." }
        return state.interrupted()
    }

    suspend fun recover(
        session: Session,
        interrupted: SessionState,
        canContinue: Boolean,
        reopen: suspend () -> Session,
    ): Session {
        uncertainDelivery = uncertainDelivery || !canContinue || !interrupted.safeToContinue()
        val wait = nextDelay(interrupted)
        val changed = withTimeoutOrNull(wait) {
            session.state.first { it.status != interrupted.status || it.turn != interrupted.turn }
        }
        val restored = when {
            changed != null -> session
            interrupted.status == SessionStatus.Unavailable -> tryReopen(session, reopen)
            else -> session
        }
        check(restored.key == session.key) { "Движок вернул другую сессию. Запуск остановлен." }
        val state = restored.state.value
        val status = state.status
        val resumed = state.turn
        check(resumed == null || resumed.id == id) { "Движок сменил запрос. Запуск остановлен." }
        if (status == SessionStatus.Idle && state.turn == null) {
            check(restored !== session && state.replayed(request.text)) {
                "Сессия восстановлена без подтверждения задачи. Повторная отправка остановлена."
            }
            resumeHistory(restored, state)
        } else if (changed == null && state == interrupted && status is SessionStatus.Failed) {
            retryFailedTurn(restored, state, status.reason)
        }
        return restored
    }

    private fun nextDelay(state: SessionState): Long {
        val failed = state.status as? SessionStatus.Failed
        val reason = failed?.reason.orEmpty().redactSecrets().take(ReasonLimit)
        check(failed == null || state.transientFailure(failed)) { "Ошибка агента. $reason" }
        val target = if (reason.isProviderConnectionError()) "с поставщиком ИИ" else "с агентом"
        val seconds = BackoffSeconds.getOrNull(attempts++)
            ?: error("Связь $target не восстановлена после ${BackoffSeconds.size} попыток. $reason")
        log("Восстановление связи $target · попытка $attempts из ${BackoffSeconds.size} · до $seconds с")
        return seconds * MillisPerSecond
    }

    private suspend fun tryReopen(session: Session, reopen: suspend () -> Session): Session =
        runCatching { reopen() }.rethrowCancellation().getOrElse { cause ->
            if (cause !is IOException && !TemporaryFailure.containsMatchIn(cause.message.orEmpty())) throw cause
            session
        }

    /** A freshly loaded ACP session may start with the engine defaults instead of the frozen settings. */
    private suspend fun resumeHistory(session: Session, history: SessionState) {
        requireConfirmedDelivery(history)
        val expected = checkNotNull(request.validatedSettings)
        if (expected != history.settings) {
            session.configureProfile(expected.profile(session.key.engine.id), preview = false)
        }
        val ready = session.state.value
        check(ready.status == SessionStatus.Idle && ready.turn == null && ready.messages == history.messages) {
            "Сессия изменилась во время восстановления. Запуск остановлен."
        }
        send(session, ready, continuation())
    }

    private suspend fun retryFailedTurn(session: Session, state: SessionState, reason: String) {
        val turn = state.turn ?: return
        when {
            turn.status == SessionTurn.Status.Rejected && !turn.accepted -> send(session, state, request)
            turn.status == SessionTurn.Status.Failed && turn.accepted -> send(session, state, continuation())
            // A provider can fail inside a turn before the first ACP update. Only ask the same
            // session to continue. Never replay the prompt or act on a transport error alone.
            turn.status == SessionTurn.Status.SendFailed && reason.isProviderTurnFailure() ->
                send(session, state, continuation())
        }
    }

    private fun requireConfirmedDelivery(state: SessionState) {
        check(!uncertainDelivery && state.safeToContinue()) {
            "Доставка ответа или завершение действия не подтверждены. Повторная отправка остановлена."
        }
    }

    /**
     * The master stopped the turn because a tool call outlived its limit. The same session continues
     * from the state it is in. Returns false when the state changed and the decision must be taken again.
     */
    suspend fun continueAfterCut(session: Session, state: SessionState): Boolean {
        check(state.turn?.status == SessionTurn.Status.Stopped) { "Остановленный ход уже сменился." }
        return send(session, state, continuation(StoppedTool))
    }

    /** Returns false when the state changed before the dispatch: nothing was sent. */
    private suspend fun send(session: Session, state: SessionState, next: SendPrompt): Boolean {
        requireConfirmedDelivery(state)
        val settings = checkNotNull(request.validatedSettings)
        verifyTurnSettings(state, settings)
        val engine = session.key.engine.id
        check(state.settings.profile(engine) == settings.profile(engine)) {
            "После восстановления изменились настройки агента. Запуск остановлен."
        }
        currentCoroutineContext().ensureActive()
        if (session.state.value != state) return false
        val action = if (next === request) "Движок не принял запрос. Повторяю отправку."
        else "Продолжаю прерванную задачу в той же сессии."
        log(action)
        request = next.copy(turnId = Uuid.random().toString())
        session.dispatch(request)
        return true
    }

    private fun continuation(text: String = ContinueTask): SendPrompt =
        SendPrompt(text, validatedSettings = request.validatedSettings)
}

internal fun SessionState.interrupted(): Boolean =
    status == SessionStatus.Unavailable || status is SessionStatus.Failed

private fun SessionState.transientFailure(failed: SessionStatus.Failed): Boolean = when (turn?.failure) {
    SessionTurn.Failure.RateLimited -> true
    null -> if (failed.reason.isProviderConnectionError()) failed.reason.isRetryableProviderError()
        else TemporaryFailure.containsMatchIn(failed.reason)
    else -> false
}

private fun SessionSettings.profile(engine: String): EngineProfile =
    AgentDataSource.Settings(this, supportsProjectWrite(this))
        .resolved(EngineProfile(engine, mode = securityMode?.current.orEmpty()))

private fun SessionState.replayed(text: String): Boolean {
    if (messages.sync != HistorySyncStatus.AVAILABLE) return false
    val last = messages.items.filterIsInstance<SessionTimelineItem.UserMessage>().lastOrNull()
    return last?.content?.filterIsInstance<SessionContent.Text>()?.joinToString("") { it.text } == text
}

internal fun SessionState.safeToContinue(): Boolean =
    questionnaires.isEmpty() && messages.items.filterIsInstance<SessionTimelineItem.ToolCall>().none {
        it.status == ToolCallStatus.IN_PROGRESS || it.status == ToolCallStatus.PENDING
    }

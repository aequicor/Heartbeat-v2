package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionListConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionPage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.test.Test
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

internal class TestEngine(
    private val scripted: Boolean = false,
    private val attachmentsSupported: Boolean = false,
) : AiEngine, AiEngineFacade {

    private object TestKey : AiEngineKey {

        override val id = "test"
        override val name = "Test"
        override val connection = AiEngineConnection.ACP
        override val description = "Local test"
    }

    override val key: AiEngineKey = TestKey
    override val state = MutableStateFlow<AiEngineState>(AiEngineState.Ready)
    override val sessions = MutableStateFlow<Map<SessionKey, SessionStatus>>(mapOf())
    override val availableEngines = MutableStateFlow(listOf(key))
    override val engines = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(mapOf(key to state.value))
    val answers = mutableListOf<SessionEvent>()
    val prompts = mutableListOf<String>()
    val logs = mutableListOf<String>()
    val events = mutableListOf<ExecutionResult.Activity>()
    val notices get() = events.filter { it.kind == "notice" }

    override fun getEngine(key: AiEngineKey): AiEngine = this

    override fun createIsolatedEngine(key: AiEngineKey, analysisDirectory: String?): AiEngine = this

    var supportsSessionTools = true
    var sessionTool: io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTool? = null

    override fun dispatch(event: AiEngineEvent) {
        check(event == AiEngineEvent.Connect)
        state.value = AiEngineState.Ready
    }

    override suspend fun getListSessions(config: SessionListConfig): SessionPage = error("Not used")

    private lateinit var active: TestSession
    val sent = Channel<SessionEvent.SendPrompt>(Channel.UNLIMITED)
    val recovering = Channel<String>(Channel.UNLIMITED)
    val restoredSettings = mutableListOf<String>()
    var dropHistory = false
    var reopened = 0
    var cancellations = 0
    var closed = 0
    var closeTimeouts = 0
    var disposed = 0

    /** Answering a permission with the first value switches the agent to the second mode; the turn runs on. */
    var modeAfterApproval: Pair<String, String>? = null

    fun interrupt(status: SessionStatus, outcome: SessionTurn.Status, reason: SessionTurn.StopReason? = null) {
        val current = active.state.value
        val turn = checkNotNull(current.turn).copy(
            status = outcome, accepted = outcome == SessionTurn.Status.Failed, stopReason = reason,
        )
        active.state.value = current.copy(status = status, turn = turn)
    }

    /** The agent reports these timeline items in the running turn. */
    fun running(vararg items: SessionTimelineItem) {
        val current = active.state.value
        active.state.value = current.copy(
            status = SessionStatus.Running,
            messages = current.messages.copy(items = current.messages.items + items),
        )
    }

    fun requestPermission(permission: PendingPermission) {
        active.state.value = active.state.value.copy(status = SessionStatus.AwaitingPermission(listOf(permission)))
    }

    /** The agent asks an unattended questionnaire mid-turn. */
    fun questionnaire(question: SessionQuestionnaire) {
        active.state.value = active.state.value.copy(questionnaires = listOf(question))
    }

    /** Cancelling ends the turn and its running calls, as the ACP layer does. */
    fun cancelled() {
        val current = active.state.value
        active.state.value = current.copy(
            status = SessionStatus.Idle,
            turn = checkNotNull(current.turn).copy(status = SessionTurn.Status.Stopped),
            messages = current.messages.copy(items = current.messages.items.map { item ->
                if (item !is SessionTimelineItem.ToolCall) item else when (item.status) {
                    ToolCallStatus.IN_PROGRESS, ToolCallStatus.PENDING ->
                        item.copy(status = ToolCallStatus.CANCELLED)
                    else -> item
                }
            }),
        )
    }

    fun complete(event: SessionEvent.SendPrompt) {
        completeWith(event, listOf(SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("done")))))
    }

    fun finishBackground(call: SessionTimelineItem.ToolCall, vararg replies: SessionTimelineItem.AgentMessage) {
        val current = active.state.value
        val items = current.messages.items.map {
            if (it.id == call.id) call.copy(status = ToolCallStatus.COMPLETED) else it
        }
        active.state.value = current.copy(messages = current.messages.copy(items = items + replies))
    }

    /** The agent reports these timeline items between prompts: a finished job started new work. */
    fun background(vararg items: SessionTimelineItem) {
        val current = active.state.value
        active.state.value = current.copy(messages = current.messages.copy(items = current.messages.items + items))
    }

    fun completeWith(event: SessionEvent.SendPrompt, messages: List<SessionTimelineItem>) {
        val current = active.state.value
        active.state.value = current.copy(
            status = SessionStatus.Idle,
            turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Completed, accepted = true),
            messages = current.messages.copy(items = current.messages.items + messages),
        )
    }

    override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session {
        if (existing == null) {
            check(!scripted || prompts.isEmpty())
            val id = if (config.preview) "preview-$closed" else prompts.size.toString()
            val created = SessionKey(key, id, workingDirectory = config.workingDirectory)
            sessionTool = config.tool
            active = TestSession(created)
        } else {
            check(existing == active.key && existing.workingDirectory == config.workingDirectory)
            check(state.value == AiEngineState.Ready)
            reopened++
            val replay = active.state.value.messages.copy(sync = HistorySyncStatus.AVAILABLE)
            active = TestSession(existing)
            if (!dropHistory) active.state.value = SessionState(SessionStatus.Idle, replay, settings(reset = true))
        }
        return active
    }

    override suspend fun closeSession(key: SessionKey) {
        check(key == active.key)
        closed++
        if (closed <= closeTimeouts) {
            active.state.value = active.state.value.copy(status = SessionStatus.Closed)
            sessions.value = mapOf(key to SessionStatus.Closed)
            error("ACP request timed out")
        }
    }

    override suspend fun dispose() {
        disposed++
    }

    private fun settings(reset: Boolean): SessionSettings {
        fun selector(id: String, selected: String, fallback: String) = SessionSettings.Selector(
            id, if (reset) fallback else selected,
            listOf(selected, fallback).map { SessionSettings.Choice(it, it) },
        )
        return SessionSettings(
            model = selector("model", "selected", "other"),
            securityMode = selector("mode", "read-only", "workspace-write"),
        )
    }

    private inner class TestSession(override val key: SessionKey) : Session {

        override val hasSessionTool = supportsSessionTools && sessionTool != null
        override val supportsEmbeddedResources = attachmentsSupported
        override val supportsImagePrompts = attachmentsSupported
        private val window = MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        override val state = MutableStateFlow(SessionState(SessionStatus.Idle, window, settings(reset = false)))
        private val grant = PermissionOption("yes", "Grant", "allow_once")
        private val reject = PermissionOption("no", "Reject", "reject_once")
        private val persist = PermissionOption("never", "Never", "reject_always")
        private val choice = PendingPermission("one", "tool", "Question", listOf(grant, persist, reject))
        private val command = PendingPermission(
            "two", "command", "Run check", listOf(
                PermissionOption("proceed_once_and_switch_to_default", "Switch and allow", "allow_once"),
                PermissionOption("proceed_always_project", "Always", "allow_always"),
                PermissionOption("proceed_once", "Allow", "allow_once"),
                reject,
            ),
        )

        override suspend fun selectSetting(id: String, value: String): SessionSettings {
            restoredSettings += "$id:$value"
            val current = state.value.settings
            val selected = when (id) {
                "mode" -> current.copy(securityMode = current.securityMode?.copy(current = value))
                "model" -> current.copy(model = current.model?.copy(current = value))
                else -> error("Unknown setting")
            }
            state.value = state.value.copy(settings = selected)
            return selected
        }

        override fun dispatch(event: SessionEvent) {
            when (event) {
                is SessionEvent.SendPrompt -> {
                    prompts.add(event.text)
                    val turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Running)
                    if (scripted) {
                        val user = SessionTimelineItem.UserMessage(turn.id, listOf(SessionContent.Text(event.text)))
                        val history = state.value.messages
                        state.value = state.value.copy(
                            status = SessionStatus.Running, turn = turn,
                            messages = history.copy(items = history.items + user),
                        )
                        sent.trySend(event)
                        return
                    }
                    val permissions = if (prompts.size == 1) {
                        listOf(choice, choice, command)
                    } else listOf(choice)
                    state.value = state.value.copy(
                        status = SessionStatus.AwaitingPermission(permissions), turn = turn,
                    )
                }
                SessionEvent.Cancel -> cancellations++
                is SessionEvent.AnswerPermission -> respond(event, event.requestId)
                is SessionEvent.CancelPermission -> respond(event, event.requestId)
                is SessionEvent.AnswerQuestionnaire -> respond(event, event.requestId)
                else -> error("Unexpected event")
            }
        }

        private fun respond(event: SessionEvent, id: String) {
            answers.add(event)
            val current = state.value
            val answered = (event as? SessionEvent.AnswerPermission)?.optionId
            val switched = modeAfterApproval?.takeIf { answered == it.first }
            if (switched != null) {
                val mode = checkNotNull(current.settings.securityMode)
                val settings = current.settings.copy(securityMode = mode.copy(current = switched.second))
                state.value = current.copy(settings = settings)
                return
            }
            state.value = when {
                // Keep the old permission in the snapshot and report unrelated activity.
                prompts.size == 1 && id == "one" -> current.copy(turn = current.turn?.copy(accepted = true))
                prompts.size == 1 && id == "two" -> current.copy(
                    status = SessionStatus.AwaitingPermission(listOf(choice)),
                    questionnaires = listOf(SessionQuestionnaire("question", "Choose a label", listOf())),
                )
                else -> {
                    val reply = SessionTimelineItem.AgentMessage("done", listOf(SessionContent.Text("done")))
                    current.copy(
                        status = SessionStatus.Idle,
                        messages = window.copy(items = listOf(reply)),
                        turn = current.turn?.copy(status = SessionTurn.Status.Completed),
                        questionnaires = listOf(),
                    )
                }
            }
        }
    }
}

package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.AcpMethod.AgentMethods.V1
import com.agentclientprotocol.model.CancelNotification
import com.agentclientprotocol.model.ContentBlock
import com.agentclientprotocol.model.CreateElicitationResponse
import com.agentclientprotocol.model.ElicitationAction
import com.agentclientprotocol.model.ElicitationSchema
import com.agentclientprotocol.model.PermissionOptionId
import com.agentclientprotocol.model.PromptRequest
import com.agentclientprotocol.model.RequestPermissionOutcome
import com.agentclientprotocol.model.RequestPermissionRequest
import com.agentclientprotocol.model.SessionId
import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.StopReason
import com.agentclientprotocol.protocol.AcpExpectedError
import com.agentclientprotocol.protocol.AcpRequestCancelledException
import com.agentclientprotocol.protocol.JsonRpcException
import com.agentclientprotocol.protocol.Protocol
import com.agentclientprotocol.protocol.invoke
import com.agentclientprotocol.rpc.JsonRpcErrorCode
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.ContextWindowUsage
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionBackgroundTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSubagents
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpServer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

@OptIn(UnstableApi::class)
internal class AcpSession(
    initialKey: SessionKey,
    private val currentEngineKey: () -> AiEngineKey,
    private val protocol: Protocol,
    private val scope: CoroutineScope,
    private val replay: Boolean,
    private val imagePrompts: Boolean,
    private val embeddedContext: Boolean,
    val projectId: String? = null,
    private val mcpEndpoint: McpProjectEndpoint? = null,
    private val mcpServers: List<SessionMcpServer> = emptyList(),
    private val analysisOnly: Boolean = false,
    private val onStatus: (SessionStatus) -> Unit,
) : Session, SessionSubagents {

    override val supportsEmbeddedResources: Boolean get() = embeddedContext

    override val supportsImagePrompts: Boolean get() = imagePrompts

    private data class Permission(
        val request: PendingPermission,
        val childId: SessionId?,
        val answer: CompletableDeferred<RequestPermissionOutcome> = CompletableDeferred(),
    )

    private data class Questionnaire(
        val request: SessionQuestionnaire,
        val childId: SessionId?,
        val answer: CompletableDeferred<ElicitationAction> = CompletableDeferred(),
    )

    private val lock = Any()
    private val id = SessionId(initialKey.id)
    private val timeline = AcpTimeline()
    private val children = AcpSubagents()
    override val subagents = children.state

    private val permissions = linkedMapOf<String, Permission>()
    private val questionnaires = linkedMapOf<String, Questionnaire>()
    private var status: SessionStatus = SessionStatus.Unavailable
    private var history = if (replay) HistorySyncStatus.LOADING else HistorySyncStatus.LOCAL_ONLY
    private var prompt: Job? = null
    private var promptGeneration = 0L
    private var promptAccepted = false
    private var cancelling = false
    private var turn: SessionTurn? = null
    private var contextWindowUsage: ContextWindowUsage? = null
    private var terminated = false
    private val backgroundTurns = linkedMapOf<String, SessionBackgroundTurn>()
    private var backgroundId: String? = null
    private val backgroundToolTurns = mutableMapOf<String, String>()

    private val isBetweenPrompts: Boolean
        get() = status == SessionStatus.Idle || status is SessionStatus.Failed
    val configuration = AcpSessionSettings(id, protocol, lock, ::publish)

    @Volatile
    private var sessionKey = initialKey

    override val key: SessionKey
        get() {
            val current = sessionKey
            val engine = currentEngineKey()
            if (current.engine == engine) return current
            return SessionKey(engine, current.id, current.title, current.workingDirectory, current.updatedAt)
        }

    private val sessionState = MutableStateFlow(snapshot)
    override val state = sessionState.asStateFlow()

    override fun dispatch(event: SessionEvent) {
        synchronized(lock) {
            when (event) {
                is SessionEvent.SendPrompt -> sendPrompt(event)
                SessionEvent.Cancel -> cancel()
                is SessionEvent.AnswerPermission -> answerPermission(event)
                is SessionEvent.CancelPermission -> cancelPermission(event)
                is SessionEvent.AnswerQuestionnaire -> answerQuestionnaire(event)
                SessionEvent.LoadPreviousPartition, SessionEvent.LoadNextPartition -> Unit
            }
        }
    }

    override suspend fun selectSetting(id: String, value: String): SessionSettings =
        selectSetting(id, SessionSettings.Value.ChoiceId(value))

    override suspend fun selectSetting(id: String, value: SessionSettings.Value): SessionSettings =
        configuration.select(id, value) {
            check(!terminated && isBetweenPrompts && permissions.isEmpty() && questionnaires.isEmpty())
        }

    fun opened() = synchronized(lock) {
        if (replay) history = HistorySyncStatus.AVAILABLE
        timeline.breakMessage()
        status = SessionStatus.Idle
        publish()
    }

    fun announceSubagent(parentId: SessionId, childId: SessionId, update: kotlinx.serialization.json.JsonObject) =
        synchronized(lock) {
            if (!terminated) children.announce(parentId.value, childId.value, update, history == HistorySyncStatus.LOADING)
        }

    fun updateSubagent(id: SessionId, update: SessionUpdate) = synchronized(lock) {
        if (!terminated) children.update(id.value, update)
    }

    fun update(update: SessionUpdate) = synchronized(lock) {
        if (!terminated) {
            if (status == SessionStatus.Running && (update is SessionUpdate.UserMessageChunk ||
                    update is SessionUpdate.AgentMessageChunk || update is SessionUpdate.AgentThoughtChunk ||
                    update is SessionUpdate.ToolCall || update is SessionUpdate.ToolCallUpdate)
            ) {
                promptAccepted = true
            }
            when (update) {
                is SessionUpdate.UsageUpdate -> {
                    val cost = update.cost
                    contextWindowUsage = ContextWindowUsage(
                        update.used, update.size,
                        cost?.amount ?: contextWindowUsage?.cost,
                        cost?.currency ?: contextWindowUsage?.currency,
                    )
                }
                is SessionUpdate.UserMessageChunk -> {
                    // Live user prompts are recorded when sent. User chunks supply replay history.
                    if (status != SessionStatus.Running) timeline.userChunk(update)
                }
                is SessionUpdate.ConfigOptionUpdate -> return@synchronized configuration.update(update.configOptions)
                is SessionUpdate.CurrentModeUpdate -> return@synchronized configuration.updateMode(update.currentModeId)
                is SessionUpdate.AgentMessageChunk -> recordBackgroundItem(
                    timeline.agentChunk(update.content, update.messageId?.value),
                )
                is SessionUpdate.AgentThoughtChunk -> recordBackgroundItem(
                    timeline.agentChunk(update.content, update.messageId?.value, reasoning = true),
                )
                is SessionUpdate.ToolCall -> updateTool(timeline.toolCall(update))
                is SessionUpdate.ToolCallUpdate -> updateTool(timeline.toolCallUpdate(update))
                is SessionUpdate.SessionInfoUpdate -> {
                    val current = key
                    sessionKey = SessionKey(
                        current.engine,
                        current.id,
                        update.title ?: current.title,
                        current.workingDirectory,
                        update.updatedAt ?: current.updatedAt,
                    )
                }
                else -> Unit
            }
            publish()
        }
    }

    suspend fun requestPermission(
        request: RequestPermissionRequest,
        childId: SessionId? = null,
    ): PermissionReply {
        if (analysisOnly) return PermissionReply(RequestPermissionOutcome.Cancelled)
        val form = request.questionForm()
        if (form != null && hasNoToolAction(request, childId)) {
            val message = form.fields.singleOrNull()?.title ?: "Вопросы агента"
            val answer = requestQuestionnaire(message, childId) { id, title ->
                SessionQuestionnaire(id, title, form.fields)
            }
            // Tool updates can arrive while the form is open. An answer cannot approve a late command.
            return if (hasNoToolAction(request, childId)) form.reply(answer.action)
            else PermissionReply(RequestPermissionOutcome.Cancelled)
        }
        val permission = synchronized(lock) {
            if (!acceptsRequests || request.options.isEmpty()) {
                return PermissionReply(RequestPermissionOutcome.Cancelled)
            }
            val tool = if (childId == null) {
                if (status == SessionStatus.Running) promptAccepted = true
                timeline.toolCallUpdate(request.toolCall).also {
                    if (isBetweenPrompts) backgroundTurn()
                    recordBackgroundItem(it)
                }
            } else {
                children.update(childId.value, request.toolCall)
                val item = children.state.value.first { it.id == childId.value }.items
                    .filterIsInstance<SessionTimelineItem.ToolCall>().first { it.id == "tool-${request.toolCall.toolCallId.value}" }
                item.copy(
                    id = "${childId.value}/${item.id}",
                    title = "${children.title(childId.value)}: ${item.title}",
                )
            }
            val requestId = UUID.randomUUID().toString()
            Permission(
                PendingPermission(
                    requestId,
                    tool.id,
                    tool.title,
                    request.options.map { PermissionOption(it.optionId.value, it.name, it.kind.name.lowercase()) },
                    tool,
                ),
                childId,
            ).also {
                permissions[requestId] = it
                publish()
            }
        }
        return try {
            PermissionReply(permission.answer.await())
        } finally {
            synchronized(lock) {
                permissions.remove(permission.request.requestId)
                publish()
            }
        }
    }

    private fun hasNoToolAction(request: RequestPermissionRequest, childId: SessionId?): Boolean = synchronized(lock) {
        val items = if (childId == null) timeline.items else {
            children.state.value.firstOrNull { it.id == childId.value }?.items.orEmpty()
        }
        val previous = items.firstOrNull { it.id == "tool-${request.toolCall.toolCallId.value}" }
        previous == null || previous is SessionTimelineItem.ToolCall && previous.isQuestionOnly()
    }

    suspend fun requestQuestionnaire(
        message: String,
        schema: ElicitationSchema,
        childId: SessionId? = null,
    ): CreateElicitationResponse = requestQuestionnaire(message, childId, schema::toQuestionnaire)

    private suspend fun requestQuestionnaire(
        message: String,
        childId: SessionId?,
        create: (String, String) -> SessionQuestionnaire,
    ): CreateElicitationResponse {
        val questionnaire = synchronized(lock) {
            if (!acceptsRequests) {
                return CreateElicitationResponse(ElicitationAction.Cancel)
            }
            if (childId == null) {
                if (status == SessionStatus.Running) promptAccepted = true else backgroundTurn()
            }
            val title = if (childId == null) message else "${children.title(childId.value)}: $message"
            val requestId = UUID.randomUUID().toString()
            Questionnaire(create(requestId, title), childId).also {
                questionnaires[requestId] = it
                publish()
            }
        }
        return try {
            CreateElicitationResponse(questionnaire.answer.await())
        } finally {
            synchronized(lock) {
                if (questionnaires.remove(questionnaire.request.id) != null) publish()
            }
        }
    }

    fun terminate(finalStatus: SessionStatus, cancelTurn: Boolean = false) {
        mcpEndpoint?.close()
        synchronized(lock) {
            if (cancelTurn) cancel()
            terminated = true
            val currentTurn = turn
            if (currentTurn?.status == SessionTurn.Status.Running) {
                turn = currentTurn.copy(status = promptFailureStatus())
            }
            status = finalStatus
            children.disconnect()
            clearRequests(includeChildren = true)
            prompt?.cancel()
            publish()
        }
    }

    private fun rejectPrompt(event: SessionEvent.SendPrompt, failure: SessionTurn.Failure, message: String) {
        turn = event.turnId?.let { SessionTurn(it, SessionTurn.Status.Rejected, failure = failure) }
        promptAccepted = false
        status = SessionStatus.Failed(message)
        publish()
    }

    @Suppress("TooGenericExceptionCaught") // The session reports RPC and transport failures through its state.
    private fun sendPrompt(event: SessionEvent.SendPrompt) {
        if (!isBetweenPrompts || permissions.isNotEmpty() || questionnaires.isNotEmpty()) return
        val validated = event.validatedSettings
        val actual = configuration.current.securityMode
        val expected = validated?.securityMode
        val sameMode = actual?.id == expected?.id && actual?.current == expected?.current &&
            actual?.choices.isNullOrEmpty() == expected?.choices.isNullOrEmpty()
        val available = actual == null || actual.choices.isEmpty() || actual.choices.any { it.id == actual.current }
        if (validated != null && (!sameMode || !available || actual?.currentConfirmed == false)) {
            promptAccepted = false
            turn = event.turnId?.let { SessionTurn(it, SessionTurn.Status.Rejected) }
            status = SessionStatus.Failed("Режим агента изменился. Проверьте выбор перед отправкой")
            publish()
            return
        }
        val content = event.toAcpPromptContent(imagePrompts)
        val hasImageBlocks = content.any { it is ContentBlock.Image }
        when {
            !imagePrompts && hasImageBlocks -> {
                rejectPrompt(event, SessionTurn.Failure.ImageUnsupported, "Движок не поддерживает изображения в запросе")
                return
            }
            !embeddedContext && content.any { it is ContentBlock.Resource } -> {
                rejectPrompt(
                    event, SessionTurn.Failure.EmbeddedResourceUnsupported,
                    "Движок не поддерживает встроенные ресурсы в запросе",
                )
                return
            }
        }
        if (content.isEmpty()) return
        backgroundId = null
        val generation = ++promptGeneration
        status = SessionStatus.Running
        promptAccepted = false
        cancelling = false
        timeline.userPrompt(event.text)
        turn = event.turnId?.let { SessionTurn(it, SessionTurn.Status.Running) }
        publish()
        prompt = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var finalStatus: SessionStatus = SessionStatus.Idle
            var stopReason: StopReason? = null
            var failure: Exception? = null
            try {
                event.beforeDispatch()
                coroutineContext.ensureActive()
                stopReason = V1.SessionPrompt(protocol, PromptRequest(id, content)).stopReason
            } catch (error: CancellationException) {
                finalStatus = SessionStatus.Unavailable
                throw error
            } catch (_: AcpRequestCancelledException) {
                stopReason = StopReason.CANCELLED
            } catch (error: Exception) {
                finalStatus = SessionStatus.Failed(error.failureReason())
                failure = error
            } finally {
                synchronized(lock) {
                    if (generation == promptGeneration && status == SessionStatus.Running) {
                        val reason = stopReason?.toTurnStopReason()
                        val outcome = when {
                            stopReason == null -> promptFailureStatus(failure)
                            reason != null -> SessionTurn.Status.Stopped
                            else -> SessionTurn.Status.Completed
                        }
                        if (outcome == SessionTurn.Status.Stopped) timeline.cancelTools()
                        timeline.breakMessage()
                        status = finalStatus
                        val acknowledged = stopReason != null && stopReason != StopReason.CANCELLED
                        if (acknowledged || outcome == SessionTurn.Status.Failed) {
                            promptAccepted = true
                        }
                        turn = turn?.copy(status = outcome, stopReason = reason)
                        clearRequests()
                        publish()
                    }
                }
            }
        }
    }

    @Suppress("TooGenericExceptionCaught") // Dispatch is a non-throwing boundary for transport failures.
    private fun cancel() {
        if (isBetweenPrompts && (permissions.isNotEmpty() || questionnaires.isNotEmpty())) {
            try {
                V1.SessionCancel(protocol, CancelNotification(id))
            } catch (error: Exception) {
                status = SessionStatus.Failed(error.failureReason())
            } finally {
                clearRequests()
                publish()
            }
            return
        }
        if (status == SessionStatus.Running && !cancelling) {
            cancelling = true
            try {
                V1.SessionCancel(protocol, CancelNotification(id))
            } catch (error: Exception) {
                status = SessionStatus.Failed(error.failureReason())
                turn = turn?.copy(status = promptFailureStatus())
                prompt?.cancel()
            } finally {
                clearRequests()
                publish()
            }
        }
    }

    private val acceptsRequests: Boolean
        get() = !terminated && (isBetweenPrompts || status == SessionStatus.Running && !cancelling)

    private fun backgroundTurn(): SessionBackgroundTurn {
        val id = backgroundId ?: UUID.randomUUID().toString().also { backgroundId = it }
        return backgroundTurns.getOrPut(id) { SessionBackgroundTurn(id, Instant.now().toString()) }
    }

    private fun recordBackgroundItem(item: SessionTimelineItem) {
        val known = backgroundToolTurns[item.id]?.let(backgroundTurns::get)
        if (known == null && !isBetweenPrompts) return
        val background = known ?: backgroundTurn()
        if (item is SessionTimelineItem.ToolCall) backgroundToolTurns[item.id] = background.id
        val index = background.items.indexOfFirst { it.id == item.id }
        val items = if (index == -1) background.items + item else background.items.toMutableList().apply {
            set(index, item)
        }
        backgroundTurns[background.id] = background.copy(items = items)
    }

    private fun updateTool(tool: SessionTimelineItem.ToolCall) {
        recordBackgroundItem(tool)
        fillPermissionCommand(tool)
    }

    private fun fillPermissionCommand(tool: SessionTimelineItem.ToolCall) {
        val command = tool.command ?: return
        // An approval request can arrive before the update that supplies the command.
        permissions.replaceAll { _, permission ->
            val request = permission.request
            val pendingTool = request.tool
            if (pendingTool != null && pendingTool.id == tool.id && pendingTool.command == null) {
                permission.copy(
                    request = request.copy(
                        tool = pendingTool.copy(
                            command = command,
                            workingDirectory = pendingTool.workingDirectory ?: tool.workingDirectory,
                        ),
                    ),
                )
            } else {
                permission
            }
        }
    }

    private fun answerPermission(event: SessionEvent.AnswerPermission) {
        val permission = permissions[event.requestId] ?: return
        if (permission.request.options.none { it.id == event.optionId }) return
        permissions.remove(event.requestId)
        publish()
        val outcome = RequestPermissionOutcome.Selected(PermissionOptionId(event.optionId))
        permission.answer.complete(outcome)
    }

    private fun cancelPermission(event: SessionEvent.CancelPermission) {
        val permission = permissions.remove(event.requestId) ?: return
        publish()
        permission.answer.complete(RequestPermissionOutcome.Cancelled)
    }

    private fun answerQuestionnaire(event: SessionEvent.AnswerQuestionnaire) {
        val questionnaire = questionnaires.remove(event.requestId) ?: return
        publish()
        questionnaire.answer.complete(event.answer.toElicitationAction())
    }

    private fun promptFailureStatus(failure: Exception? = null): SessionTurn.Status = when {
        promptAccepted -> SessionTurn.Status.Failed
        failure is AcpExpectedError -> SessionTurn.Status.Rejected
        failure is JsonRpcException && failure.code in RejectionCodes -> SessionTurn.Status.Rejected
        else -> SessionTurn.Status.SendFailed
    }

    private fun clearRequests(includeChildren: Boolean = false) {
        permissions.values.filter { includeChildren || it.childId == null }.forEach {
            permissions.remove(it.request.requestId)
            it.answer.complete(RequestPermissionOutcome.Cancelled)
        }
        questionnaires.values.filter { includeChildren || it.childId == null }.forEach {
            questionnaires.remove(it.request.id)
            it.answer.complete(ElicitationAction.Cancel)
        }
    }

    private val snapshot: SessionState
        get() {
            val pending = permissions.values.map(Permission::request)
            val effectiveStatus = if (pending.isEmpty()) status else SessionStatus.AwaitingPermission(pending)
            return SessionState(
                status = effectiveStatus,
                messages = MessageWindow(timeline.items, MessageWindowCursor(), history),
                settings = configuration.current,
                turn = turn?.copy(accepted = promptAccepted),
                contextWindowUsage = contextWindowUsage,
                questionnaires = questionnaires.values.map(Questionnaire::request),
                backgroundTurns = backgroundTurns.values.toList(),
                mcpServers = if (terminated) emptyList() else mcpServers,
            )
        }

    private fun publish() {
        val current = snapshot
        sessionState.value = current
        onStatus(current.status)
    }
}

private fun StopReason.toTurnStopReason(): SessionTurn.StopReason? = when (this) {
    StopReason.END_TURN -> null
    StopReason.MAX_TOKENS -> SessionTurn.StopReason.MaxTokens
    StopReason.MAX_TURN_REQUESTS -> SessionTurn.StopReason.MaxTurnRequests
    StopReason.REFUSAL -> SessionTurn.StopReason.Refusal
    StopReason.CANCELLED -> SessionTurn.StopReason.Cancelled
}

// An internal or unknown error alone cannot confirm whether a turn was admitted.
private val RejectionCodes = setOf(
    JsonRpcErrorCode.INVALID_REQUEST.code,
    JsonRpcErrorCode.METHOD_NOT_FOUND.code,
    JsonRpcErrorCode.INVALID_PARAMS.code,
    JsonRpcErrorCode.AUTH_REQUIRED.code,
    JsonRpcErrorCode.RESOURCE_NOT_FOUND.code,
)

package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aiengine.api.session.chatSearchLinks
import io.github.aequicor.heartbeat.features.aiengine.api.session.chatSearchQuery
import io.github.aequicor.heartbeat.features.aistudio.domain.util.isSubagentToolName
import io.github.aequicor.heartbeat.features.aistudio.domain.util.subagentNameFromOutput
import io.github.aequicor.heartbeat.features.aistudio.data.dao.reasoningPreview
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.AttachmentTransferException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.BackgroundReplyIdPrefix
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentTransferMode
import io.github.aequicor.heartbeat.features.aistudio.domain.model.BackgroundChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAgentSettings
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentMessageAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class ChatEngineConversationDataSourceImpl(
    private val session: Session,
    private val attachments: ChatAttachmentDataSource,
    private val validateSecurityMode: suspend () -> SessionSettings,
    private val inspectSettings: (() -> SessionSettingsPreparation)? = null,
    private val closeSession: suspend () -> Unit,
) : ChatEngineConversationDataSource {

    private val mutex = Mutex()
    private var cancelled = false
    private var runningId: String? = null

    override val settings get() = session.state.value.settings.toDomain()
    override val settingsPreparation get() = inspectSettings?.invoke()

    override val agentSettingsUpdates = session.state.mapNotNull {
        settingsPreparation?.let { prepared -> ChatAgentSettings(session.key.engine.id, session.key.id, prepared) }
    }.distinctUntilChanged()

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun setAgentSetting(key: AcpSettingKey, value: SessionSettings.Value) {
        val before = checkNotNull(settingsPreparation)
        val id = before.additionalSettingId(key, value)
        val after = session.selectSetting(id, value)
        after.confirmAdditionalSetting(id, value)
    }

    @Throwable(AttachmentTransferException::class, CancellationException::class)
    override suspend fun resolveAttachmentUri(file: AttachmentFile, transferMode: AttachmentTransferMode): String {
        val uri = try {
            attachments.reference(file.location)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw AttachmentTransferException("Не удалось открыть «${file.name}»", failure)
        }
        when (transferMode) {
            AttachmentTransferMode.Resource -> if (
                !session.supportsEmbeddedResources &&
                !(session.supportsImagePrompts && file.mimeType?.startsWith("image/", ignoreCase = true) == true)
            ) {
                throw AttachmentTransferException("Агент не поддерживает встроенные ресурсы")
            }
            AttachmentTransferMode.ResourceLink -> if (
                session.key.engine.connection != AiEngineConnection.ACP || !uri.startsWith("file:", ignoreCase = true)
            ) {
                throw AttachmentTransferException("Агент не может открыть ссылку на «${file.name}»")
            }
        }
        return uri
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun select(id: String, value: String): ChatEngineOptions {
        if (settingsPreparation?.manages(id) == true) {
            throw ChatTurnException("Настройка задана в движке")
        }
        return session.selectSetting(id, value).toDomain()
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun send(
        text: String,
        snapshots: List<SentMessageAttachment>,
        beforeDispatch: suspend () -> Unit,
        update: suspend (ChatEngineTurn) -> Unit,
    ) {
        val validated = try {
            validateSecurityMode()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ChatTurnException) {
            throw failure
        } catch (failure: Exception) {
            throw ChatTurnException("Не удалось подтвердить режим агента", failure, notDispatched = true)
        }
        val turnId = Uuid.random().toString()
        val start = mutex.withLock {
            if (cancelled) return@withLock null
            val state = session.state.value
            if (state.status is SessionStatus.AwaitingPermission || state.questionnaires.isNotEmpty()) {
                throw ChatTurnException("Ответьте на запрос агента перед отправкой", notDispatched = true)
            }
            if (state.status != SessionStatus.Idle && state.status !is SessionStatus.Failed) {
                throw ChatTurnException("Сессия движка недоступна", notDispatched = true)
            }
            val offset = state.messages.items.size
            val promptFiles = snapshots.map(::promptResource)
            session.dispatch(SessionEvent.SendPrompt(
                text, turnId, promptFiles = promptFiles, validatedSettings = validated, beforeDispatch = beforeDispatch,
            ))
            if (session.state.value.turn?.id != turnId) {
                throw ChatTurnException("Агент не принял сообщение", notDispatched = true)
            }
            runningId = turnId
            offset
        }
        if (start == null) {
            update(ChatEngineTurn(status = ChatEngineTurn.Status.CancelledBeforeDispatch))
            return
        }
        try {
            // A fast engine can replace Running in its StateFlow before the collector starts.
            update(ChatEngineTurn(status = ChatEngineTurn.Status.Running))
            var accepted = false
            val output = TurnOutput()
            session.state.first { state ->
                val turn = state.turn?.takeIf { it.id == turnId }
                accepted = accepted || turn?.accepted == true
                val missingTurnStatus = if (accepted) ChatEngineTurn.Status.Failed else ChatEngineTurn.Status.SendFailed
                val status = turn?.status?.toDomain() ?: missingTurnStatus
                val running = status == ChatEngineTurn.Status.Running
                val permission = (state.status as? SessionStatus.AwaitingPermission)?.requests?.firstOrNull()
                    ?.takeIf { running }?.toChatPermission()
                val backgroundIds = state.backgroundTurns.flatMapTo(mutableSetOf()) { background ->
                    background.items.map(SessionTimelineItem::id)
                }
                val items = state.messages.items.drop(start).filterNot { it.id in backgroundIds }
                val progress = output.read(items, status, permission).copy(
                    questionnaire = state.questionnaires.firstOrNull().takeIf { running },
                    accepted = accepted,
                )
                val updateWithFailure = when (turn?.failure) {
                    SessionTurn.Failure.RateLimited -> progress.copy(failure = ChatHistoryEntry.ReplyFailure.RateLimited)
                    SessionTurn.Failure.ImageUnsupported -> progress.copy(rejection = ChatEngineTurn.Rejection.ImageUnsupported)
                    SessionTurn.Failure.EmbeddedResourceUnsupported ->
                        progress.copy(rejection = ChatEngineTurn.Rejection.EmbeddedResourceUnsupported)
                    SessionTurn.Failure.ImageDroppedInSession ->
                        progress.copy(rejection = ChatEngineTurn.Rejection.ImageDroppedInSession)
                    null -> progress
                }
                update(updateWithFailure)
                status != ChatEngineTurn.Status.Running
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    if (session.state.value.turn?.let { it.id == turnId && it.status == SessionTurn.Status.Running } == true) {
                        session.dispatch(SessionEvent.Cancel)
                    }
                    runningId = null
                }
            }
        }
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun observeBackground(update: suspend (BackgroundChatTurn) -> Unit) {
        val observed = mutableMapOf<String, List<SessionTimelineItem>>()
        val outputs = mutableMapOf<String, TurnOutput>()
        var pending: BackgroundChatTurn? = null
        session.state.first { state ->
            val background = state.backgroundTurns.lastOrNull()
            val request = if (background != null && state.turn?.status != SessionTurn.Status.Running) {
                val permission = (state.status as? SessionStatus.AwaitingPermission)?.requests?.firstOrNull()
                val questionnaire = state.questionnaires.firstOrNull()
                if (permission != null || questionnaire != null) {
                    BackgroundChatTurn(background.id, permission = permission?.toChatPermission(), questionnaire = questionnaire)
                } else null
            } else null
            if (request != pending) {
                update(request ?: BackgroundChatTurn(checkNotNull(pending).id))
                pending = request
            }
            for (turn in state.backgroundTurns) {
                if (observed[turn.id] == turn.items) continue
                val progress = outputs.getOrPut(turn.id) { TurnOutput() }.read(turn.items, ChatEngineTurn.Status.Completed)
                val visible = progress.text.isNotBlank() || !progress.interim.isNullOrBlank() ||
                    progress.artifacts.isNotEmpty() || progress.steps.any { step ->
                        step.events.any { it.kind != ChatHistoryEntry.EventKind.Thinking }
                    }
                if (visible) {
                    val time = turn.startedAt.substringAfter('T').take(5)
                    update(BackgroundChatTurn(turn.id, reply = ChatHistoryEntry.Reply(
                        id = BackgroundReplyIdPrefix + turn.id, time = time, text = progress.text, promptId = null,
                        interim = progress.interim, status = ChatHistoryEntry.ReplyStatus.Completed,
                        steps = progress.steps, result = null, retryAllowed = false, artifacts = progress.artifacts,
                    )))
                }
                observed[turn.id] = turn.items
            }
            state.status == SessionStatus.Closed || state.status == SessionStatus.Unavailable
        }
    }

    private inner class TurnOutput {

        private val decoded = mutableMapOf<Pair<SessionContent, String?>, ChatAttachment?>()
        private val attachedReferences = mutableSetOf<SessionContent.Resource>()
        private val replyFiles = linkedMapOf<String, ChatAttachment>()
        private val toolFiles = mutableMapOf<String, MutableMap<String, ChatAttachment>>()
        private val htmlEdits = mutableMapOf<Pair<String, SessionContent.Resource>, ChatAttachment>()

        private suspend fun receive(content: SessionContent, directory: String?): ChatAttachment? {
            if (content is SessionContent.Text) return null
            val key = content to directory
            if (key !in decoded) decoded[key] = attachments.receiveAgentAttachment(content, directory)
            return decoded[key]?.also { if (content is SessionContent.Resource) attachedReferences.add(content) }
        }

        suspend fun read(
            items: List<SessionTimelineItem>,
            status: ChatEngineTurn.Status,
            permission: ChatTurn.Permission? = null,
        ): ChatEngineTurn {
            for (item in items) {
                when (item) {
                    is SessionTimelineItem.AgentMessage -> if (!item.reasoning) {
                        for (content in item.content) {
                            val file = receive(content, session.key.workingDirectory) ?: continue
                            replyFiles.recordAttachment(file)
                        }
                    }
                    is SessionTimelineItem.ToolCall -> for (result in item.output) {
                        val html = item.htmlEditReference(result)
                        val content = html ?: item.attachmentContent(result) ?: continue
                        val directory = item.workingDirectory ?: session.key.workingDirectory
                        val file = if (html != null) {
                            val key = item.id to html
                            htmlEdits[key] ?: attachments.receiveWorkspaceHtml(html, directory, result as ToolOutput.Diff)
                                ?.also { htmlEdits[key] = it }
                        } else receive(content, directory)
                        if (file == null) continue
                        if (item.isGeneratedImage(file) || html != null) replyFiles.recordAttachment(file)
                        else toolFiles.getOrPut(item.id) { linkedMapOf() }.recordAttachment(file)
                    }
                    is SessionTimelineItem.UserMessage, is SessionTimelineItem.ContextCompaction -> Unit
                }
            }
            val turn = items.toChatTurn(
                status, permission, toolFiles.mapValues { it.value.values.toList() }, attachedReferences,
            )
            if (status != ChatEngineTurn.Status.Running) {
                for (link in agentHtmlLinks(turn.text)) {
                    val file = attachments.receiveWorkspaceHtml(link, session.key.workingDirectory) ?: continue
                    if (file.content.isNotEmpty()) replyFiles.recordAttachment(file)
                }
            }
            return turn.copy(artifacts = replyFiles.values.toList())
        }
    }

    @Throwable(CancellationException::class)
    override suspend fun cancel() = mutex.withLock {
        cancelled = true
        if (runningId != null) session.dispatch(SessionEvent.Cancel)
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun close() = closeSession()

    override fun answerPermission(requestId: String, optionId: String) =
        session.dispatch(SessionEvent.AnswerPermission(requestId, optionId))

    override fun cancelPermission(requestId: String) =
        session.dispatch(SessionEvent.CancelPermission(requestId))

    override fun answerQuestionnaire(requestId: String, answer: QuestionnaireAnswer) =
        session.dispatch(SessionEvent.AnswerQuestionnaire(requestId, answer))
}

private fun SessionTimelineItem.ToolCall.isGeneratedImage(file: ChatAttachment): Boolean =
    status == ToolCallStatus.COMPLETED && title == "Image generation" &&
        file.mimeType?.startsWith("image/") == true

private fun MutableMap<String, ChatAttachment>.recordAttachment(file: ChatAttachment) {
    val existing = getOrPut(file.id) { file }
    if (existing.mimeType?.startsWith("image/", ignoreCase = true) == true &&
        existing.name.isGeneratedImageStorageName() && !file.name.isGeneratedImageStorageName()
    ) {
        this[file.id] = existing.copy(name = file.name, source = existing.source?.copy(name = file.name))
    }
}

private fun PendingPermission.toChatPermission(): ChatTurn.Permission {
    val paths = tool?.paths.orEmpty().ifEmpty { listOfNotNull(tool?.inputPath) }
    return ChatTurn.Permission(
        requestId,
        description,
        options.map { ChatTurn.Option(it.id, it.label, it.kind) },
        paths,
        tool?.command,
        tool?.workingDirectory,
        tool?.requestedAccess,
    )
}

private fun SessionTurn.Status.toDomain(): ChatEngineTurn.Status = when (this) {
    SessionTurn.Status.Running -> ChatEngineTurn.Status.Running
    SessionTurn.Status.Completed -> ChatEngineTurn.Status.Completed
    SessionTurn.Status.Stopped -> ChatEngineTurn.Status.Stopped
    SessionTurn.Status.Rejected -> ChatEngineTurn.Status.Rejected
    SessionTurn.Status.SendFailed -> ChatEngineTurn.Status.SendFailed
    SessionTurn.Status.Failed -> ChatEngineTurn.Status.Failed
}

private fun promptResource(snapshot: SentMessageAttachment): SessionEvent.PromptFile = when (snapshot) {
    is SentMessageAttachment.Resource -> SessionEvent.PromptFile.Resource(
        uri = snapshot.uri,
        name = snapshot.metadata.name,
        content = when (val content = snapshot.content) {
            is SentMessageAttachment.Resource.Content.Text -> SessionEvent.PromptFile.Resource.Content.Text(content.value)
            is SentMessageAttachment.Resource.Content.Binary ->
                SessionEvent.PromptFile.Resource.Content.Binary(content.base64)
        },
        mimeType = snapshot.metadata.mimeType,
        description = snapshot.metadata.description,
    )

    is SentMessageAttachment.ResourceLink -> SessionEvent.PromptFile.ResourceLink(
        uri = snapshot.uri,
        name = snapshot.metadata.name,
        mimeType = snapshot.metadata.mimeType,
        sizeBytes = snapshot.metadata.sizeBytes,
        description = snapshot.metadata.description,
    )
}

internal fun SessionContent.display(): String = when (this) {
    is SessionContent.Text -> text
    is SessionContent.Resource -> title ?: uri
    is SessionContent.Artifact -> ""
}

internal fun ToolOutput.display(): String = when (this) {
    is ToolOutput.Content -> when (val content = value) {
        is SessionContent.Artifact -> when (val payload = content.payload) {
            is SessionContent.Artifact.Payload.Text -> payload.text
            is SessionContent.Artifact.Payload.Base64 -> content.fileName()
        }
        else -> content.display()
    }
    is ToolOutput.Diff -> path + "\n" + newText
    is ToolOutput.Terminal -> id
    // Terminal streams may contain file contents or credentials. Only persist the exit code.
    is ToolOutput.Command -> exitCode?.let { "Код возврата $it" }.orEmpty()
}

internal fun List<SessionTimelineItem>.toChatTurn(
    status: ChatEngineTurn.Status,
    permission: ChatTurn.Permission? = null,
    toolFiles: Map<String, List<ChatAttachment>> = emptyMap(),
    attachedReferences: Set<SessionContent.Resource> = emptySet(),
): ChatEngineTurn {
    val steps = mutableListOf<ChatHistoryEntry.Step>()
    val events = mutableListOf<ChatHistoryEntry.Event>()
    val summaries = mutableListOf<String>()
    val preparation = mutableListOf<String>()
    val answer = StringBuilder()
    val lastWork = indexOfLast { it is SessionTimelineItem.ToolCall || it is SessionTimelineItem.AgentMessage && it.reasoning }
    val lastMessageIndex = indexOfLast { it is SessionTimelineItem.AgentMessage || it is SessionTimelineItem.ToolCall }
    val currentStatus = status.toStepStatus()
    val running = status == ChatEngineTurn.Status.Running

    fun finishToolStage(stageStatus: ChatHistoryEntry.StepStatus) {
        if (events.isEmpty()) return
        val firstTool = events.firstOrNull { it.kind != ChatHistoryEntry.EventKind.Thinking }
        val title = if (firstTool == null) "Размышления" else firstTool.operation.stageTitle()
        steps.add(ChatHistoryEntry.Step(
            events.first().id, title, "", events.stageStatus(stageStatus),
            summaries.takeIf { it.isNotEmpty() }?.joinToString("\n\n"), title, events.toList(),
        ))
        events.clear()
        summaries.clear()
    }

    forEachIndexed { index, item ->
        when (item) {
            is SessionTimelineItem.ToolCall -> {
                if (summaries.isNotEmpty()) finishToolStage(ChatHistoryEntry.StepStatus.Done)
                events.add(item.toToolEvent(toolFiles[item.id].orEmpty(), attachedReferences, currentStatus))
            }
            is SessionTimelineItem.AgentMessage -> {
                val text = item.content.filterNot {
                    !item.reasoning && it is SessionContent.Resource && it in attachedReferences
                }.joinToString("") { it.display() }
                if (item.reasoning) {
                    if (summaries.isNotEmpty()) finishToolStage(ChatHistoryEntry.StepStatus.Done)
                    val state = if (index == lastMessageIndex) currentStatus else ChatHistoryEntry.StepStatus.Done
                    events.add(item.toReasoningEvent(text, state))
                } else if (running || index < lastWork) {
                    // ACP marks both intermediate and final output as agent_message_chunk, so the position
                    // of a chunk only proves it is the answer once the turn got its terminal stopReason.
                    // Until then every message stays inside the work line as an interim result.
                    if (text.isNotBlank()) {
                        if (events.isEmpty()) preparation.add(text)
                        else summaries.add(text)
                    }
                } else {
                    answer.append(text)
                }
            }
            is SessionTimelineItem.UserMessage, is SessionTimelineItem.ContextCompaction -> Unit
        }
    }
    finishToolStage(currentStatus)
    return ChatEngineTurn(
        answer.toString(), steps, permission, status,
        preparation.takeIf { it.isNotEmpty() }?.joinToString("\n\n"),
    )
}

private fun ChatEngineTurn.Status.toStepStatus(): ChatHistoryEntry.StepStatus = when (this) {
    ChatEngineTurn.Status.Running -> ChatHistoryEntry.StepStatus.Current
    ChatEngineTurn.Status.Completed -> ChatHistoryEntry.StepStatus.Done
    ChatEngineTurn.Status.Stopped, ChatEngineTurn.Status.CancelledBeforeDispatch -> ChatHistoryEntry.StepStatus.Stopped
    ChatEngineTurn.Status.Rejected, ChatEngineTurn.Status.SendFailed, ChatEngineTurn.Status.Failed -> ChatHistoryEntry.StepStatus.Failed
}

private fun SessionTimelineItem.AgentMessage.toReasoningEvent(text: String, state: ChatHistoryEntry.StepStatus) =
    ChatHistoryEntry.Event(
        id, "Размышления", text.reasoningPreview(), text, ChatHistoryEntry.EventKind.Thinking, state,
        null, ChatHistoryEntry.DetailFormat.Markdown, null, ChatHistoryEntry.ToolOperation.THINK,
    )

private fun SessionTimelineItem.ToolCall.toToolEvent(
    files: List<ChatAttachment>,
    attachedReferences: Set<SessionContent.Resource>,
    turnStatus: ChatHistoryEntry.StepStatus,
): ChatHistoryEntry.Event {
    val state = when (status) {
        ToolCallStatus.PENDING, ToolCallStatus.IN_PROGRESS -> turnStatus
        ToolCallStatus.COMPLETED -> ChatHistoryEntry.StepStatus.Done
        ToolCallStatus.FAILED -> ChatHistoryEntry.StepStatus.Failed
        ToolCallStatus.CANCELLED -> ChatHistoryEntry.StepStatus.Stopped
    }
    val operation = kind?.let { ChatHistoryEntry.ToolOperation.valueOf(it.name) }
    val textOutput = if (files.isEmpty()) output else output.filterNot { output ->
        when (val content = (output as? ToolOutput.Content)?.value) {
            is SessionContent.Artifact -> true
            is SessionContent.Resource -> content in attachedReferences
            else -> false
        }
    }
    val read = if (operation == ChatHistoryEntry.ToolOperation.READ && status == ToolCallStatus.COMPLETED) {
        val content = textOutput.singleOrNull() as? ToolOutput.Content
        (content?.value as? SessionContent.Text)?.text?.let(DshReadEnvelope::matchEntire)
    } else null
    val diff = output.toChatToolDiff()
    if (diff == null && (kind == ToolCallKind.EXECUTE || output.any { it is ToolOutput.Command })) {
        return toCommandEvent(textOutput, files, turnStatus)
    }
    val details = diff?.body ?: read?.groupValues?.get(3) ?: textOutput.joinToString("\n", transform = ToolOutput::display)
    val eventKind = when (operation) {
        ChatHistoryEntry.ToolOperation.READ, ChatHistoryEntry.ToolOperation.EDIT,
        ChatHistoryEntry.ToolOperation.DELETE, ChatHistoryEntry.ToolOperation.MOVE -> ChatHistoryEntry.EventKind.File
        ChatHistoryEntry.ToolOperation.SEARCH -> ChatHistoryEntry.EventKind.Search
        ChatHistoryEntry.ToolOperation.EXECUTE, ChatHistoryEntry.ToolOperation.THINK,
        ChatHistoryEntry.ToolOperation.FETCH, ChatHistoryEntry.ToolOperation.SWITCH_MODE,
        ChatHistoryEntry.ToolOperation.OTHER, null -> ChatHistoryEntry.EventKind.Check
    }
    val target = diff?.path ?: read?.groupValues?.get(1) ?: paths.firstOrNull() ?: inputPath
    val label = when (eventKind) {
        ChatHistoryEntry.EventKind.File -> target?.substringAfterLast('/')?.substringAfterLast('\\')
        ChatHistoryEntry.EventKind.Search -> chatSearchQuery()
        ChatHistoryEntry.EventKind.Thinking, ChatHistoryEntry.EventKind.Check -> null
    } ?: title
    val detailLabel = when {
        title.isSubagentToolName() -> details.subagentNameFromOutput()
        operation == ChatHistoryEntry.ToolOperation.EXECUTE -> workingDirectory
        eventKind == ChatHistoryEntry.EventKind.File || eventKind == ChatHistoryEntry.EventKind.Search -> target
        else -> null
    }
    val format = when {
        diff != null -> ChatHistoryEntry.DetailFormat.Diff
        read?.groupValues?.get(2)?.replace(" ", "") == "file" -> ChatHistoryEntry.DetailFormat.Code
        else -> ChatHistoryEntry.DetailFormat.Plain
    }
    return ChatHistoryEntry.Event(
        id, label, diff?.summary ?: label, details.ifBlank {
            if (eventKind == ChatHistoryEntry.EventKind.Search) listOfNotNull(chatSearchQuery())
                .plus(chatSearchLinks()).joinToString("\n") else ""
        }, eventKind, state, detailLabel, format, null, operation,
        command.takeIf { operation == ChatHistoryEntry.ToolOperation.EXECUTE },
        files,
    )
}

// DSH wraps line-numbered text and image metadata in the same read envelope.
private val DshReadEnvelope = Regex(
    """<(?:path|p a t h)>([^\r\n]+)</(?:path|p a t h)>\r?\n""" +
        """<(?:type|t y p e)>(file|f i l e|image|i m a g e)</(?:type|t y p e)>\r?\n""" +
        """<(?:content|c o n t e n t)>\r?\n([\s\S]*)\r?\n</(?:content|c o n t e n t)>""",
)

private fun ChatHistoryEntry.ToolOperation?.stageTitle(): String = when (this) {
    ChatHistoryEntry.ToolOperation.READ -> "Просмотр файлов"
    ChatHistoryEntry.ToolOperation.EDIT, ChatHistoryEntry.ToolOperation.DELETE,
    ChatHistoryEntry.ToolOperation.MOVE -> "Работа с файлами"
    ChatHistoryEntry.ToolOperation.SEARCH -> "Поиск по проекту"
    ChatHistoryEntry.ToolOperation.EXECUTE -> "Работа в терминале"
    ChatHistoryEntry.ToolOperation.THINK, ChatHistoryEntry.ToolOperation.FETCH,
    ChatHistoryEntry.ToolOperation.SWITCH_MODE, ChatHistoryEntry.ToolOperation.OTHER, null -> "Работа по запросу"
}

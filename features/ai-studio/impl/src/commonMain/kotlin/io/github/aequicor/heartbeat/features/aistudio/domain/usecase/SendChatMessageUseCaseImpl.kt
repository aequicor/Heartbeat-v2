package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import io.github.aequicor.heartbeat.features.mcp.api.McpExecutableUnavailableException

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatHistoryDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.AttachmentTransferException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentTransferMode
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentAttachmentMetadata
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentMessageAttachment
import kotlin.io.encoding.Base64
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.StudioRepositoryException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlWidgetTheme
import io.github.aequicor.heartbeat.features.aistudio.domain.model.PromptSnippet
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ImageSessionRestoredNotice
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatPrompt
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

@Inject
internal class SendChatMessageUseCaseImpl(
    private val conversations: ChatConversationDataSource,
    private val prepareChatContext: PrepareChatContextUseCase,
    private val restartEngineSession: RestartEngineSessionUseCase,
    private val files: ChatAttachmentDataSource,
    private val history: ChatHistoryDataSource,
) : SendChatMessageUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(
        sessionId: String,
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>,
        expectedDraftRevision: String,
        messageBody: ChatMessageBody?,
        started: suspend (ChatEngineConversationDataSource) -> Boolean,
        update: suspend (ChatTurn) -> Unit,
    ): Result<Unit> = runCatching {
        val prompt = text.trim()
        require(messageBody?.canSend(attachments.isNotEmpty(), hasActiveTurn = false)
            ?: ChatPrompt.canSend(prompt, attachments.isNotEmpty(), hasActiveTurn = false))
        val snapshots = attachments.map { prepareAttachment(sessionId, it) }
        val userFiles = attachments.mapIndexed { index, file ->
            val resource = snapshots.getOrNull(index) as? SentMessageAttachment.Resource ?: return@mapIndexed file
            val content = resource.content
            file.copy(
                content = when (content) {
                    is SentMessageAttachment.Resource.Content.Text -> content.value
                    is SentMessageAttachment.Resource.Content.Binary -> content.base64
                },
                size = resource.metadata.sizeBytes,
                mimeType = resource.metadata.mimeType,
                base64Encoded = content is SentMessageAttachment.Resource.Content.Binary,
                image = file.image?.takeIf { it.mimeType == resource.metadata.mimeType },
            )
        }
        currentCoroutineContext().ensureActive()
        val user = withContext(NonCancellable) {
            conversations.commitUserPrompt(
                sessionId,
                newMessage(messageId, prompt, userFiles).copy(sentAttachments = snapshots, messageBody = messageBody),
                expectedDraftRevision,
            )
        } ?: return@runCatching
        deliver(sessionId, user, started, update)
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    override suspend fun retry(
        sessionId: String,
        messageId: String,
        expectedFailedRevisionId: Long,
        started: suspend (ChatEngineConversationDataSource) -> Boolean,
        update: suspend (ChatTurn) -> Unit,
    ): Result<Unit> = runCatching {
        val user = withContext(NonCancellable) {
            conversations.reserveRetry(sessionId, messageId, expectedFailedRevisionId)
        }
            ?: throw ChatTurnException("Повторная отправка недоступна")
        deliver(sessionId, user, started, update)
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    override suspend fun retryEdited(
        draft: MessageEditDraft,
        started: suspend (ChatEngineConversationDataSource) -> Boolean,
        update: suspend (ChatTurn) -> Unit,
    ): Result<Unit> = runCatching {
        val prompt = draft.text.trim()
        require(draft.body?.canSend(draft.attachments.isNotEmpty(), hasActiveTurn = false)
            ?: ChatPrompt.canSend(prompt, draft.attachments.isNotEmpty(), hasActiveTurn = false))
        val conversation = if (draft.attachments.isNotEmpty() || draft.body?.hasReferenceAttachments() == true) {
            prepareChatContext(draft.sessionId).getOrElse { failure ->
                if (failure is CancellationException) throw failure
                throw AttachmentTransferException("Не удалось открыть сессию агента для отправки вложений", failure)
            }
        } else null
        val references = if (conversation == null) emptyList()
        else draft.body?.referenceAttachments(files, conversation).orEmpty()
        val snapshots = if (conversation == null) emptyList()
        else draft.attachments.map {
            prepareAttachment(draft.sessionId, it, conversation, editBinding = true, description = draft.attachmentDescriptions[it.id])
        }
        val userFiles = draft.attachments.mapIndexed { index, file ->
            val resource = snapshots.getOrNull(index) as? SentMessageAttachment.Resource ?: return@mapIndexed file
            val content = resource.content
            file.copy(
                content = when (content) {
                    is SentMessageAttachment.Resource.Content.Text -> content.value
                    is SentMessageAttachment.Resource.Content.Binary -> content.base64
                },
                size = resource.metadata.sizeBytes,
                mimeType = resource.metadata.mimeType,
                base64Encoded = content is SentMessageAttachment.Resource.Content.Binary,
                image = file.image?.takeIf { it.mimeType == resource.metadata.mimeType },
            )
        }
        currentCoroutineContext().ensureActive()
        val user = withContext(NonCancellable) {
            conversations.commitEditedRetry(
                draft.sessionId,
                newMessage(draft.targetMessageId, prompt, userFiles).copy(
                    sentAttachments = snapshots, messageBody = draft.body,
                ),
                draft.revision,
            )
        } ?: throw ChatTurnException("Исходное сообщение или черновик изменились")
        deliver(draft.sessionId, user, started, update, conversation, references)
    }.rethrowCancellation()

    @Throwable(AttachmentTransferException::class, CancellationException::class)
    private suspend fun prepareAttachment(
        sessionId: String,
        attachment: ChatAttachment,
        conversation: ChatEngineConversationDataSource? = null,
        editBinding: Boolean = false,
        description: String? = null,
    ): SentMessageAttachment {
        val snapshot = attachment.storageId?.let { id ->
            history.catalogAttachment(sessionId, id)
                ?: throw AttachmentTransferException("Вложение «${attachment.name}» недоступно в каталоге")
        }
        if (snapshot is SentMessageAttachment.Resource && (!editBinding || attachment.transferMode == AttachmentTransferMode.Resource)) {
            val meta = snapshot.metadata
            val source = AttachmentFile(
                meta.fileId, meta.name, AttachmentLocation.Original(snapshot.uri),
                meta.description, meta.mimeType, meta.sizeBytes,
            )
            conversation?.resolveAttachmentUri(source, AttachmentTransferMode.Resource)
            return snapshot.copy(metadata = meta.copy(
                fileId = attachment.id,
                name = if (editBinding) attachment.name else meta.name,
                description = if (editBinding) description else meta.description,
            ))
        }
        if (snapshot is SentMessageAttachment.ResourceLink && !snapshot.uri.startsWith("edited-image:") &&
            !snapshot.uri.startsWith("diagram-copy:") &&
            (!editBinding || attachment.transferMode == AttachmentTransferMode.ResourceLink)
        ) {
            val meta = snapshot.metadata
            val source = AttachmentFile(
                meta.fileId, meta.name, AttachmentLocation.Original(snapshot.uri),
                meta.description, meta.mimeType, meta.sizeBytes,
            )
            val uri = conversation?.resolveAttachmentUri(source, AttachmentTransferMode.ResourceLink) ?: snapshot.uri
            try {
                files.inspect(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                throw AttachmentTransferException("Не удалось открыть «${attachment.name}»", failure)
            }
            return snapshot.copy(metadata = meta.copy(
                fileId = attachment.id,
                name = if (editBinding) attachment.name else meta.name,
                description = if (editBinding) description else meta.description,
            ))
        }

        val file = attachment.source ?: snapshot?.let {
            AttachmentFile(attachment.id, attachment.name, AttachmentLocation.Original(it.uri), description, attachment.mimeType, attachment.size)
        } ?: throw AttachmentTransferException("Не удалось найти источник «${attachment.name}»")
        val transferMode = if (snapshot == null || editBinding) attachment.transferMode else AttachmentTransferMode.Resource
        val uri = conversation?.resolveAttachmentUri(file, transferMode) ?: files.reference(file.location)
        val metadata = SentAttachmentMetadata(
            file.id, attachment.name, if (editBinding) description else file.description, file.mimeType, file.sizeBytes,
        )
        return try {
            if (transferMode == AttachmentTransferMode.ResourceLink) {
                val current = files.inspect(files.reference(file.location))
                return SentMessageAttachment.ResourceLink(
                    metadata.copy(mimeType = current.mimeType ?: file.mimeType, sizeBytes = current.sizeBytes),
                    uri,
                )
            }

            val bytes = files.read(files.reference(file.location), ChatImage.MaxBytes).second
            if (bytes.size > ChatImage.MaxBytes) {
                throw AttachmentTransferException("Файл «${file.name}» превышает лимит встроенного ресурса")
            }
            val image = ChatImage.identify(bytes)
            val text = if (image == null) {
                runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
                    .getOrNull()?.takeUnless { '\u0000' in it }
            } else null
            val content = if (text != null) SentMessageAttachment.Resource.Content.Text(text)
            else SentMessageAttachment.Resource.Content.Binary(Base64.encode(bytes))
            val mimeType = image?.mimeType ?: file.mimeType ?: if (text != null) "text/plain" else "application/octet-stream"
            SentMessageAttachment.Resource(metadata.copy(mimeType = mimeType, sizeBytes = bytes.size.toLong()), uri, content)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: AttachmentTransferException) {
            throw failure
        } catch (failure: Exception) {
            throw AttachmentTransferException("Не удалось прочитать «${file.name}»", failure)
        }
    }

    private suspend fun deliver(
        sessionId: String,
        user: ChatHistoryEntry.User,
        started: suspend (ChatEngineConversationDataSource) -> Boolean,
        update: suspend (ChatTurn) -> Unit,
        preparedConversation: ChatEngineConversationDataSource? = null,
        preparedReferences: List<SentMessageAttachment>? = null,
    ) {
        var turn = ChatTurn(user = user)
        val replyId = Uuid.random().toString()
        var savedUser = user
        val save: suspend (ChatTurn) -> Unit = { snapshot ->
            val messages = listOfNotNull(snapshot.user.takeUnless { it == savedUser }, snapshot.reply)
            if (messages.isNotEmpty()) conversations.save(sessionId, messages)
            savedUser = snapshot.user
        }
        var dispatchStarted = false
        try {
            currentCoroutineContext().ensureActive()
            update(turn)
            val conversation = preparedConversation ?: prepareChatContext(sessionId).getOrThrow()
            if (preparedConversation == null) {
                for (snapshot in user.sentAttachments) {
                    val meta = snapshot.metadata
                    val source = AttachmentFile(
                        meta.fileId, meta.name, AttachmentLocation.Original(snapshot.uri),
                        meta.description, meta.mimeType, meta.sizeBytes,
                    )
                    val mode = if (snapshot is SentMessageAttachment.ResourceLink) AttachmentTransferMode.ResourceLink
                    else AttachmentTransferMode.Resource
                    conversation.resolveAttachmentUri(source, mode)
                }
            }
            val context = user.messageBody
            val widgetTheme = currentCoroutineContext()[HtmlWidgetTheme]
            val text = if (context != null && (context.reply != null || context.hasQuotes)) {
                context.withReferenceContext(widgetTheme)
            } else PromptSnippet.expand(user.text, widgetTheme)
            val attachments = user.sentAttachments +
                (preparedReferences ?: context?.referenceAttachments(files, conversation).orEmpty())
            val prompt = text.withHtmlMarkupYaml(context?.htmlMarkup.orEmpty(), user.sentAttachments.map { it.metadata })
            if (started(conversation)) {
                var activeConversation = conversation
                var imageFixAttempted = false
                val turnHasImages = attachments.any {
                    it.metadata.mimeType?.startsWith("image/", ignoreCase = true) == true
                }
                coroutineScope {
                    val checkpointLock = Mutex()
                    var scheduledCheckpoint: Job? = null
                    var lastWrite = TimeSource.Monotonic.markNow()
                    var savedReply: ChatHistoryEntry.Reply? = null
                    var imageFixRequested = false

                    suspend fun checkpoint() = withContext(NonCancellable) {
                        val reply = checkNotNull(turn.reply).takeIf { it.hasContent || savedReply != null }
                        try {
                            save(turn.copy(reply = reply))
                            savedReply = reply
                        } catch (_: StudioRepositoryException) {
                            // A later snapshot can save the full turn without interrupting the engine.
                        }
                        lastWrite = TimeSource.Monotonic.markNow()
                    }

                    val dispatchBoundary: suspend () -> Unit = {
                        checkpointLock.withLock {
                            val startedTurn = turn.copy(user = turn.user.copy(dispatchStarted = true))
                            withContext(NonCancellable) { save(startedTurn) }
                            turn = startedTurn
                            dispatchStarted = true
                        }
                    }
                    val progressHandler: suspend (ChatEngineTurn) -> Unit = { progress ->
                        checkpointLock.withLock {
                            if (progress.rejection == ChatEngineTurn.Rejection.ImageDroppedInSession &&
                                !imageFixAttempted && turnHasImages
                            ) {
                                imageFixRequested = true
                                return@withLock
                            }
                            turn = turn.updated(replyId, progress)
                            if (!turn.running) {
                                scheduledCheckpoint?.cancel()
                                scheduledCheckpoint = null
                                finishTurn(turn, save, update)
                                return@withLock
                            }
                            val reply = checkNotNull(turn.reply)
                            val withdrawsSavedContent = savedReply?.let(reply::withdrawsContentFrom) == true
                            if (!withdrawsSavedContent) update(turn)
                            val firstContent = reply.hasContent && savedReply?.hasContent != true
                            val firstAnswerText = reply.text.isNotBlank() && savedReply?.text.isNullOrBlank()
                            val receivedArtifact = reply.fileCount > (savedReply?.fileCount ?: 0)
                            val accepted = turn.user.delivery == ChatHistoryEntry.Delivery.Sent && savedUser != turn.user
                            val changed = savedReply != null && savedReply != reply
                            val remaining = StreamCheckpointInterval - lastWrite.elapsedNow()
                            if (accepted || withdrawsSavedContent || firstContent || firstAnswerText || receivedArtifact ||
                                (changed && remaining <= Duration.ZERO)
                            ) {
                                scheduledCheckpoint?.cancel()
                                scheduledCheckpoint = null
                                checkpoint()
                            } else if (changed && scheduledCheckpoint == null) {
                                scheduledCheckpoint = launch {
                                    delay(remaining)
                                    checkpointLock.withLock {
                                        scheduledCheckpoint = null
                                        if (turn.reply != savedReply) checkpoint()
                                    }
                                }
                            }
                            // Keep a running correction pending until the matching draft is durable.
                            if (withdrawsSavedContent && savedReply === reply) update(turn)
                        }
                    }

                    while (true) {
                        imageFixRequested = false
                        val result = runCatching {
                            activeConversation.send(
                                prompt, attachments,
                                beforeDispatch = if (dispatchStarted) ({}) else dispatchBoundary,
                                update = progressHandler,
                            )
                        }
                        withContext(NonCancellable) {
                            checkpointLock.withLock { scheduledCheckpoint?.cancel() }
                        }
                        result.getOrThrow()
                        if (!imageFixRequested) break
                        imageFixAttempted = true
                        currentCoroutineContext().ensureActive()
                        turn = turn.copy(reply = null)
                        activeConversation = restartEngineSession(sessionId, activeConversation).getOrThrow()
                        for (snapshot in user.sentAttachments) {
                            val meta = snapshot.metadata
                            val source = AttachmentFile(
                                meta.fileId, meta.name, AttachmentLocation.Original(snapshot.uri),
                                meta.description, meta.mimeType, meta.sizeBytes,
                            )
                            val mode = if (snapshot is SentMessageAttachment.ResourceLink) {
                                AttachmentTransferMode.ResourceLink
                            } else {
                                AttachmentTransferMode.Resource
                            }
                            activeConversation.resolveAttachmentUri(source, mode)
                        }
                    }
                    if (imageFixAttempted) {
                        val reply = turn.reply?.takeIf { it.hasContent && it.notice == null }
                        if (reply != null) {
                            turn = turn.copy(reply = reply.copy(notice = ImageSessionRestoredNotice))
                            checkpoint()
                            update(turn)
                        }
                    }
                }
            } else {
                turn = turn.interrupted("Отправка отменена", retryAllowed = true)
                finishTurn(turn, save, update)
            }
        } catch (cancelled: CancellationException) {
            val error = if (dispatchStarted) "Результат отправки неизвестен" else "Отправка отменена"
            if (turn.running) {
                finishInterruptedTurn(turn.interrupted(error, retryAllowed = !dispatchStarted), cancelled, save, update)
            }
            throw cancelled
        } catch (failure: Exception) {
            if (turn.running) {
                val turnFailure = failure as? ChatTurnException
                val notDispatched = !dispatchStarted || turnFailure?.notDispatched == true
                val error = when {
                    !notDispatched -> "Результат отправки неизвестен"
                    failure is StudioRepositoryException -> "Не удалось сохранить черновик"
                    failure is McpExecutableUnavailableException || failure is AttachmentTransferException -> failure.message.orEmpty()
                    else -> turnFailure?.message ?: "Не удалось открыть сессию движка"
                }
                finishTurn(turn.interrupted(error, ChatHistoryEntry.ReplyStatus.Failed, retryAllowed = notDispatched), save, update)
            }
            throw failure
        }
    }

    private suspend fun finishTurn(
        turn: ChatTurn,
        save: suspend (ChatTurn) -> Unit,
        update: suspend (ChatTurn) -> Unit,
    ) {
        try {
            saveFinalTurn(turn, save)
        } finally {
            update(turn)
        }
    }

    private suspend fun finishInterruptedTurn(
        stopped: ChatTurn,
        cancelled: CancellationException,
        save: suspend (ChatTurn) -> Unit,
        update: suspend (ChatTurn) -> Unit,
    ) {
        withContext(NonCancellable) {
            try {
                saveFinalTurn(stopped, save)
            } catch (failure: Exception) {
                if (failure !== cancelled) cancelled.addSuppressed(failure)
            }
            try {
                update(stopped)
            } catch (failure: Exception) {
                if (failure !== cancelled) cancelled.addSuppressed(failure)
            }
        }
    }

    private suspend fun saveFinalTurn(turn: ChatTurn, save: suspend (ChatTurn) -> Unit) = withContext(NonCancellable) {
        try {
            save(turn)
        } catch (_: StudioRepositoryException) {
            save(turn)
        }
    }

    private fun newMessage(id: String, text: String, attachments: List<ChatAttachment>) = ChatHistoryEntry.User(
        id = id, time = Clock.System.now().toString().substringAfter('T').take(5),
        text = text, promptId = null, files = attachments, delivery = ChatHistoryEntry.Delivery.Sending,
        error = null, answers = false, scenario = ChatHistoryEntry.Scenario.Standard, access = ChatHistoryEntry.Access.Workspace,
        retryAllowed = false,
    )
}

private val StreamCheckpointInterval = 250.milliseconds

private val ChatHistoryEntry.Reply.hasContent: Boolean
    get() = text.isNotBlank() || !interim.isNullOrBlank() || steps.isNotEmpty() || artifacts.isNotEmpty()

private val ChatHistoryEntry.Reply.fileCount: Int
    get() = artifacts.size + steps.sumOf { step -> step.events.sumOf { it.files.size } }

private fun ChatHistoryEntry.Reply.withdrawsContentFrom(saved: ChatHistoryEntry.Reply): Boolean {
    if (!text.startsWith(saved.text) || !interim.orEmpty().startsWith(saved.interim.orEmpty())) return true
    if (saved.steps.isEmpty()) return false
    val currentSteps = steps.associateBy(ChatHistoryEntry.Step::id)
    val withdrawsStepText = saved.steps.any { previous ->
        val current = currentSteps[previous.id]
        !current?.details.orEmpty().startsWith(previous.details) ||
            !current?.result.orEmpty().startsWith(previous.result.orEmpty())
    }
    if (withdrawsStepText) return true
    val savedThoughts = saved.steps.flatMap(ChatHistoryEntry.Step::events)
        .filter { it.kind == ChatHistoryEntry.EventKind.Thinking }
    if (savedThoughts.isEmpty()) return false
    val currentDetails = steps.flatMap(ChatHistoryEntry.Step::events).associate { it.id to it.details }
    return savedThoughts.any { thought -> currentDetails[thought.id]?.startsWith(thought.details) != true }
}

private fun ChatTurn.interrupted(
    error: String,
    status: ChatHistoryEntry.ReplyStatus = ChatHistoryEntry.ReplyStatus.Stopped,
    retryAllowed: Boolean = false,
): ChatTurn {
    val delivered = user.delivery == ChatHistoryEntry.Delivery.Sent
    return copy(
        user = if (delivered) user else user.copy(
            delivery = ChatHistoryEntry.Delivery.Failed, error = error, retryAllowed = retryAllowed,
        ),
        reply = reply?.takeIf { delivered }?.let { current ->
            current.copy(status = status, steps = current.steps.map { it.stop() })
        },
        permission = null,
        questionnaire = null,
        running = false,
    )
}

private fun ChatTurn.updated(replyId: String, progress: ChatEngineTurn): ChatTurn {
    val status = when (progress.status) {
        ChatEngineTurn.Status.Running -> ChatHistoryEntry.ReplyStatus.Working
        ChatEngineTurn.Status.Completed -> ChatHistoryEntry.ReplyStatus.Completed
        ChatEngineTurn.Status.Stopped -> ChatHistoryEntry.ReplyStatus.Stopped
        ChatEngineTurn.Status.Failed -> ChatHistoryEntry.ReplyStatus.Failed
        ChatEngineTurn.Status.CancelledBeforeDispatch -> return interrupted("Отправка отменена", retryAllowed = true)
        ChatEngineTurn.Status.Rejected -> {
            val error = when (progress.rejection) {
                ChatEngineTurn.Rejection.ImageUnsupported,
                ChatEngineTurn.Rejection.ImageDroppedInSession,
                -> "Выбранная модель или подключение не поддерживает изображения"
                ChatEngineTurn.Rejection.EmbeddedResourceUnsupported -> "Движок не поддерживает встроенные ресурсы"
                null -> "Движок отклонил сообщение"
            }
            return interrupted(error, retryAllowed = true)
        }
        ChatEngineTurn.Status.SendFailed -> return if (user.dispatchStarted) interrupted("Результат отправки неизвестен")
        else interrupted("Не удалось начать отправку", retryAllowed = true)
    }
    val assistant = ChatHistoryEntry.Reply(
        replyId, user.time, progress.text, user.id, progress.interim, status,
        if (status == ChatHistoryEntry.ReplyStatus.Working) progress.steps else progress.steps.map { it.stop() }, null,
        retryAllowed = false,
        failure = progress.failure.takeIf { status == ChatHistoryEntry.ReplyStatus.Failed },
        artifacts = (reply?.artifacts.orEmpty() + progress.artifacts).distinctBy(ChatAttachment::id),
    )
    val delivered = user.delivery == ChatHistoryEntry.Delivery.Sent || progress.accepted ||
        assistant.hasContent || progress.permission != null || progress.questionnaire != null
    val running = status == ChatHistoryEntry.ReplyStatus.Working
    val hasReply = reply != null || assistant.hasContent || status == ChatHistoryEntry.ReplyStatus.Failed
    val delivery = when {
        status == ChatHistoryEntry.ReplyStatus.Stopped && !delivered -> ChatHistoryEntry.Delivery.Failed
        running && !delivered -> ChatHistoryEntry.Delivery.Sending
        else -> ChatHistoryEntry.Delivery.Sent
    }
    return copy(
        user = user.copy(
            delivery = delivery,
            error = "Отправка отменена".takeIf { delivery == ChatHistoryEntry.Delivery.Failed },
        ),
        reply = assistant.takeIf { delivery != ChatHistoryEntry.Delivery.Failed && (running || hasReply) },
        permission = progress.permission,
        questionnaire = progress.questionnaire,
        running = running,
    )
}

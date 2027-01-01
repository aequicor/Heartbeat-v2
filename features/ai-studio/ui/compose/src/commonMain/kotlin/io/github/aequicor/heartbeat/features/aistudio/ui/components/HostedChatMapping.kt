package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.designsystem.chat.HbAuroraChatAdapter
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraDraftReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraMessageReference
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import org.jetbrains.compose.resources.decodeToImageBitmap
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.ChatMessage
import ru.aequicor.uikit.chat.Delivery
import ru.aequicor.uikit.chat.MessagePart
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.MessageTarget
import ru.aequicor.uikit.chat.OutputKind
import ru.aequicor.uikit.chat.QuoteMarker
import ru.aequicor.uikit.chat.ReferenceFragment
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.UserMessage

internal fun Screen.File.hostedFile(editableCatalog: Boolean = false): ChatFile = ChatFile(
    id = id,
    name = name,
    mime = mimeType ?: image?.mimeType ?: ChatFile.mediaType(name),
    size = sourceSizeBytes,
    description = description.orEmpty(),
    preview = image?.thumbnailBytes()?.let { bytes -> runCatching { bytes.decodeToImageBitmap() }.getOrNull() },
    originalUri = originalUri ?: managedCopyPath,
    deferred = deferredReading,
    canLink = canDeferReading,
    canEdit = !isCatalogSelection || editableCatalog,
)

internal fun AuroraReferenceSelection.hostedTarget(): MessageTarget = MessageTarget(
    part = when (kind) {
        AuroraReferenceSelection.Kind.Message, AuroraReferenceSelection.Kind.FinalResult -> MessagePart.Body
        AuroraReferenceSelection.Kind.Reasoning -> MessagePart.History
        AuroraReferenceSelection.Kind.InterimResult -> MessagePart.Interim
        AuroraReferenceSelection.Kind.ToolCall -> MessagePart.Tool
        AuroraReferenceSelection.Kind.ToolResult -> MessagePart.Output
        AuroraReferenceSelection.Kind.Attachment -> MessagePart.Attachment
    },
    stepId = stepId,
    eventId = eventId,
    fileId = attachmentId,
    range = range?.let { TextRange(it.start, it.endExclusive) },
)

internal fun MessageReference.heartbeatSelection(messages: List<Screen.Message>): AuroraReferenceSelection? {
    val id = sourceId ?: return null
    val source = messages.firstOrNull { it.id == id }
    val revision = sourceRevision?.toLongOrNull() ?: when (source) {
        is Screen.User -> source.revisionId
        is Screen.Reply -> source.revisionId
        null -> null
    }
    val kind = kindFor(source)
    val range = target.range?.takeUnless { it.collapsed }?.let {
        AuroraReferenceSelection.Range(it.min + (target.blockStart ?: 0), it.max + (target.blockStart ?: 0))
    }
    return AuroraReferenceSelection(id, kind, target.stepId, target.eventId, target.fileId,
        range, selectedText = text.takeIf { range != null }, revisionId = revision)
}

private fun MessageReference.kindFor(source: Screen.Message?): AuroraReferenceSelection.Kind =
    when (target.part) {
        MessagePart.Body -> if (source is Screen.Reply &&
            target.range != null) AuroraReferenceSelection.Kind.FinalResult
            else AuroraReferenceSelection.Kind.Message
        MessagePart.Interim -> AuroraReferenceSelection.Kind.InterimResult
        MessagePart.History, MessagePart.Step -> AuroraReferenceSelection.Kind.Reasoning
        MessagePart.Tool -> AuroraReferenceSelection.Kind.ToolCall
        MessagePart.Output -> AuroraReferenceSelection.Kind.ToolResult
        MessagePart.Code -> when {
            target.eventId != null -> AuroraReferenceSelection.Kind.ToolResult
            source is Screen.Reply -> AuroraReferenceSelection.Kind.FinalResult
            else -> AuroraReferenceSelection.Kind.Message
        }
        MessagePart.Attachment -> AuroraReferenceSelection.Kind.Attachment
    }

internal fun AuroraMessageReference.hostedReference(
    messages: List<Screen.Message>,
    includePreviews: Boolean = true,
): MessageReference {
    val source = resolveSource(messages)
    val fragment = replyPreviewFragment ?: fragments.firstOrNull()
    return MessageReference(
        sourceId = source?.messageId ?: sourceIdentity,
        text = preview,
        author = if (isUser) "Пользователь" else "Агент",
        target = source?.hostedTarget() ?: MessageTarget(),
        format = fragment?.format.hostedFormat(),
        fragments = fragments.map { ReferenceFragment(it.text, it.format.hostedFormat()) },
        files = attachments.mapIndexed { index, attachment ->
            val image = attachment.image
            ChatFile(
                id = "${sourceIdentity}:$index",
                name = attachment.name,
                mime = image?.mimeType ?: ChatFile.mediaType(attachment.name),
                size = attachment.size,
                preview = if (includePreviews) image?.thumbnailBytes()
                    ?.let { bytes -> runCatching { bytes.decodeToImageBitmap() }.getOrNull() } else null,
                canLink = false,
            )
        },
        sourceRevision = sourceRevision,
    )
}

private fun AuroraMessageReference.Format?.hostedFormat(): OutputKind = when (this) {
    AuroraMessageReference.Format.Plain -> OutputKind.Text
    AuroraMessageReference.Format.Code -> OutputKind.Code
    AuroraMessageReference.Format.Diff -> OutputKind.Diff
    else -> OutputKind.Markdown
}

internal fun Screen.Draft.hostedDraft(
    messages: List<Screen.Message>,
    files: List<Screen.File>,
    mappedQuotes: List<MessageReference>? = null,
    mappedReply: MessageReference? = null,
    mappedFiles: List<ChatFile>? = null,
): ChatDraft {
    val parts = references?.nodes
    val text = if (parts == null) text.replace(QuoteMarker, '\uFFFD') else buildString {
        parts.forEach { part ->
            when (part) {
                is AuroraDraftReferences.Part.Text -> append(part.value.replace(QuoteMarker, '\uFFFD'))
                is AuroraDraftReferences.Part.Quote -> append(QuoteMarker)
            }
        }
    }
    return ChatDraft(
        text = text,
        quotes = mappedQuotes ?: parts.orEmpty().filterIsInstance<AuroraDraftReferences.Part.Quote>()
            .map { it.reference.hostedReference(messages) },
        files = mappedFiles ?: files.map { it.hostedFile(editableCatalog = replacesFailedMessage) },
        replyTo = mappedReply ?: references?.reply?.hostedReference(messages),
        editingId = editingMessageId,
        selection = TextRange(selectionStart.coerceIn(0, text.length), selectionEnd.coerceIn(0, text.length)),
    )
}

internal fun Screen.Message.hostedMessage(
    messages: List<Screen.Message>,
    live: Screen.LiveText,
    subagents: List<Screen.Subagent> = listOf(),
): ChatMessage = when (this) {
    is Screen.User -> asHostedUser(messages)
    is Screen.Reply -> asHostedReply(live, subagents)
}

private fun Screen.User.asHostedUser(messages: List<Screen.Message>): UserMessage = UserMessage(
    id = id,
    content = Screen.Draft(text = text, references = references).hostedDraft(
        messages = messages,
        files = files,
        mappedFiles = files.map { it.hostedFile().copy(ownerMessageId = id) },
    ),
    time = time,
    delivery = when (delivery) {
        Screen.Delivery.Sending -> Delivery.Sending
        Screen.Delivery.Sent -> Delivery.Delivered
        Screen.Delivery.Failed -> Delivery.Failed
    },
    error = error,
    retryAllowed = retryAllowed,
    promptId = promptId,
    canEdit = !answers,
)

private fun Screen.Reply.asHostedReply(
    live: Screen.LiveText,
    subagents: List<Screen.Subagent>,
): AgentMessage = HbAuroraChatAdapter.reply(
    id = id,
    text = live.textFor(id) ?: text,
    steps = steps.map { it.hostedStep(id, subagents) },
    status = when (status) {
        Screen.ReplyStatus.Working -> ReplyStatus.Running
        Screen.ReplyStatus.Completed -> ReplyStatus.Completed
        Screen.ReplyStatus.Stopped -> ReplyStatus.Stopped
        Screen.ReplyStatus.Failed -> ReplyStatus.Failed
    },
    interim = interim,
).copy(
    time = time,
    files = hostedArtifacts(),
    error = notice ?: failure?.let { "Слишком много запросов" },
    retryAllowed = retryAllowed && status == Screen.ReplyStatus.Failed,
    promptId = promptId,
)

/** Reply targets a message, except that a tool's call is its own reply target. */
internal fun AuroraReferenceSelection.hostedReplySource(): AuroraReferenceSelection = when (kind) {
    AuroraReferenceSelection.Kind.ToolCall, AuroraReferenceSelection.Kind.ToolResult,
    AuroraReferenceSelection.Kind.Attachment -> if (eventId != null) {
        copy(kind = AuroraReferenceSelection.Kind.ToolCall, attachmentId = null, range = null, selectedText = null)
    } else AuroraReferenceSelection(messageId, AuroraReferenceSelection.Kind.Message, revisionId = revisionId)
    else -> AuroraReferenceSelection(messageId, AuroraReferenceSelection.Kind.Message, revisionId = revisionId)
}

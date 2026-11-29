package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionWorkState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Anchor
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Delivery
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Message
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.NavigationStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.uuid.Uuid

@Serializable
internal data class AuroraWorkspace(
    val selectedId: String,
    val chats: List<AuroraChat>,
    val serial: Long = 0,
    val collapsedNavigation: Set<String> = setOf(),
    val expandedProjects: Set<String> = setOf(),
    val archivedChats: Set<String> = setOf(),
) {
    fun recover(): AuroraWorkspace = copy(chats = chats.map(AuroraChat::recover))

    fun insert(chat: AuroraChat): AuroraWorkspace {
        val project = chat.summary.project
        val ordered = chats.toMutableList()
        val index = ordered.indexOfFirst { it.summary.project == project }.coerceAtLeast(0)
        ordered.add(index, chat)
        return copy(chats = ordered, collapsedNavigation = collapsedNavigation - "project:$project")
    }

    fun activeChats(): Sequence<Chat> = chats.asSequence().map(AuroraChat::summary).filterNot { it.id in archivedChats }
}

@Serializable
internal data class AuroraChat(
    val summary: Chat,
    val draft: String = "",
    val anchor: Anchor = Anchor(),
    val attachments: List<File> = listOf(),
    val messages: List<Message> = listOf(),
    val interrupted: Reply? = null,
    val mockId: String? = null,
    @Transient val payloadLoaded: Boolean = true,
    @Transient val persistedThroughDomain: Boolean = false,
    @Transient val historyAtLoad: List<Message> = listOf(),
    @Transient val olderBefore: Long? = null,
    @Transient val draftRevision: String? = null,
    @Transient val loadedDraftRevision: String? = null,
    @Transient val messageBody: ChatMessageBody? = null,
    @Transient val messageEditDraft: MessageEditDraft? = null,
    @Transient val messageEditConflict: Boolean = false,
    @Transient val draftSelectionStart: Int = 0,
    @Transient val draftSelectionEnd: Int = 0,
) {

    fun editDraft(
        text: String = draft,
        files: List<File> = attachments,
        body: ChatMessageBody? = messageBody.takeIf { text == draft },
        selectionStart: Int = draftSelectionStart.coerceAtMost(body?.selectionLength() ?: text.length),
        selectionEnd: Int = draftSelectionEnd.coerceAtMost(body?.selectionLength() ?: text.length),
    ): AuroraChat =
        if (text == draft && files == attachments && body == messageBody &&
            selectionStart == draftSelectionStart && selectionEnd == draftSelectionEnd
        ) this else copy(
            draft = text, attachments = files, messageBody = body,
            draftSelectionStart = selectionStart, draftSelectionEnd = selectionEnd,
            draftRevision = Uuid.random().toString(),
        )

    fun recover(): AuroraChat {
        val history = messages.map { message ->
            when (message) {
                is User -> if (message.delivery == Delivery.Sending) {
                    message.copy(delivery = Delivery.Failed, error = "Отправка прервана при закрытии приложения")
                } else message
                is Reply -> message
            }
        }
        val stopped = interrupted?.finishCurrentSteps(StepStatus.Stopped)?.copy(status = ReplyStatus.Stopped)
        return copy(messages = if (stopped == null) history else listOf(stopped) + history, interrupted = null)
    }
}

internal val Chat.workState: SessionWorkState
    get() = when (navigationStatus) {
        null -> SessionWorkState.Idle
        NavigationStatus.Unread -> SessionWorkState.Waiting
        NavigationStatus.Working -> SessionWorkState.Working
        NavigationStatus.Attention -> SessionWorkState.Demand
    }

internal fun SessionWorkState.toNavigationStatus(): NavigationStatus? = when (this) {
    SessionWorkState.Idle -> null
    SessionWorkState.Waiting -> NavigationStatus.Unread
    SessionWorkState.Working -> NavigationStatus.Working
    SessionWorkState.Demand -> NavigationStatus.Attention
}

internal fun Reply.finishCurrentSteps(status: StepStatus): Reply = copy(
    steps = steps.map { step ->
        if (step.status != StepStatus.Current) step
        else step.copy(status = status, events = step.events.map { it.finish(status) })
    },
)

private fun WorkEvent.finish(finalStatus: StepStatus): WorkEvent = when {
    status != StepStatus.Current -> this
    kind == WorkEventKind.Thinking -> copy(
        status = finalStatus,
        title = if (finalStatus == StepStatus.Done) "Размышления" else "Размышления прерваны",
    )
    else -> copy(status = finalStatus, summary = finalStatus.label)
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlinx.coroutines.flow.StateFlow
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatAttempt
import ru.aequicor.uikit.chat.ChatCapabilities
import ru.aequicor.uikit.chat.ChatMessage
import ru.aequicor.uikit.chat.ChatSubagent
import ru.aequicor.uikit.chat.ChatTurn
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.WorkStatus

/** A render-time view only. No domain object or mutable store is retained by the widget. */
internal class HostedSession(
    val screen: Screen,
    private val chat: Screen.Chat,
    val messages: List<Screen.Message>,
    val drafts: StateFlow<Screen.Draft>,
    val input: Screen.Draft,
    val dispatch: (AiStudioAction) -> Unit,
) {
    val id = chat.id
    val draftReady = input.chatId == id
    val draft = if (draftReady) input else Screen.Draft(chatId = id)
    val importing = id in screen.importingAttachmentsFor
    val submitting = id in screen.submittingDrafts
    val confirming = id in screen.pendingAttachments

    fun turn(): ChatTurn? {
        if (screen.activity == Screen.Activity.Idle) return null
        return ChatTurn(
            attempt = ChatAttempt(id, 0),
            userId = messages.firstOrNull { it is Screen.User }?.id,
            replyId = screen.live?.id ?: messages.firstOrNull { it is Screen.Reply }?.id ?: "pending-$id",
            sending = screen.activity == Screen.Activity.Sending,
            stopping = screen.activity == Screen.Activity.Stopping,
        )
    }

    fun capabilities(edits: HostedDraftEdits, files: HostedImports): ChatCapabilities {
        val canEdit = draftReady && !submitting && !edits.awaitingReference
        val ready = canEdit && !files.waiting
        val canSubmit = ready && !confirming && !importing
        return ChatCapabilities(
            attachments = screen.allowsFileImport || screen.fileChoices.isNotEmpty() || screen.attachments.isNotEmpty(),
            allowDeferredReading = true,
            inputEnabled = ready,
            sendEnabled = canSubmit && !screen.isPromptBlockedBySecurityMode(chat),
        )
    }

    fun open(reference: MessageReference) {
        val source = findHostedReference(reference, screen, drafts.value)
        if (source != null) dispatch(AiStudioAction.MessageReference.Jump(id, source))
    }
}

@Composable
internal fun rememberHostedMessages(session: HostedSession, live: Screen.LiveText): List<ChatMessage> {
    val messages = session.messages
    val agents = session.screen.visibleSubagents
    val history = remember(messages, agents) {
        messages.asReversed().map { it.hostedMessage(messages, Screen.LiveText(), agents) }
    }
    return remember(history, live) {
        val index = history.indexOfLast { it is AgentMessage && live.textFor(it.id) != null }
        if (index < 0) history else {
            val reply = history[index] as AgentMessage
            history.toMutableList().apply { set(index, reply.copy(text = live.textFor(reply.id).orEmpty())) }
        }
    }
}

@Composable
internal fun rememberHostedSubagents(screen: Screen): List<ChatSubagent> =
    remember(screen.visibleSubagents, screen.protocolSubagents) {
        screen.visibleSubagents.map { child ->
            val conversation = screen.protocolSubagents[child.chatId]
            ChatSubagent(
                child.chatId,
                child.title,
                if (child.running) WorkStatus.Running else WorkStatus.Completed,
                history = conversation?.messages?.let { history ->
                    history.map { it.hostedMessage(history, Screen.LiveText()) }
                },
                output = conversation?.output,
            )
        }
    }

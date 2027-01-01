package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.platform.UriHandler
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.AgentChatState
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.CompletionAction

/** One-shot commands only. A render or a restored snapshot never resends a turn. */
internal class HostedActions(
    private val session: HostedSession,
    private val model: AgentChatState,
    private val edits: HostedDraftEdits,
    private val files: HostedImports,
    private val links: UriHandler,
) {
    fun handle(action: ChatAction) {
        when (action) {
            is ChatAction.Send -> send(action)
            is ChatAction.Stop -> session.dispatch(AiStudioAction.CancelChatTurn(session.id))
            is ChatAction.Resume -> session.dispatch(AiStudioAction.Retry(action.previousId))
            is ChatAction.Completion -> complete(action)
            is ChatAction.OpenLink -> links.openUri(action.url)
            is ChatAction.OpenSubagent -> openAgent(action.id)
            else -> Unit // Requests and engine choices have their own stateful host panels.
        }
    }

    private fun openAgent(id: String) {
        val agent = session.screen.visibleSubagents.firstOrNull { it.chatId == id }
        if (agent != null) session.dispatch(agent.open)
    }

    private fun send(action: ChatAction.Send) {
        val old = session.messages.firstOrNull { it.id == action.turn.userId } as? Screen.User
        val ready = !edits.awaitingReference && !files.waiting
        when {
            old?.delivery == Screen.Delivery.Failed -> session.dispatch(AiStudioAction.Retry(old.id, old.revisionId))
            ready && edits.publish(session, action.content) -> {
                edits.history.clear()
                session.dispatch(AiStudioAction.SendChatDraft(session.id))
            }
            else -> model.editDraft(action.content, record = false)
        }
    }

    private fun complete(action: ChatAction.Completion) {
        val id = (action.item.action as? CompletionAction.Custom)?.id ?: return
        when {
            id.startsWith("attach:") -> files.fromCatalog(session, id.removePrefix("attach:"))
            id.startsWith("snippet:") -> {
                val current = model.draft
                val next = current.onlyCurrentHostedSnippet(id.removePrefix("snippet:"))
                if (next != current) model.editDraft(next)
            }
        }
    }
}

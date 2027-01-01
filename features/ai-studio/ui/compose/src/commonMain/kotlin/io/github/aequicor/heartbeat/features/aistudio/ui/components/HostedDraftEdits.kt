package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraMessageReference
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.MessageReference

/** Tracks only user intent until the store resolves a reference against the saved revision. */
internal class HostedDraftEdits {
    val history = HostedQuoteHistory<AuroraMessageReference>()
    var failed by mutableStateOf(false)
        private set
    var quote by mutableStateOf<ChatDraft?>(null)
        private set
    private var previous by mutableStateOf<Screen.Draft?>(null)
    val awaitingReference: Boolean get() = previous != null

    fun publish(session: HostedSession, next: ChatDraft): Boolean {
        val current = session.drafts.value
        if (current.chatId != session.id) return false
        val events = hostedDraftActions(session.id, current, next, session.messages, history)
        failed = events.isEmpty()
        events.forEach(session.dispatch)
        return !failed
    }

    fun accept(session: HostedSession, accepted: ChatDraft?) {
        val before = previous ?: return
        val updated = session.input
        if (updated != session.drafts.value) return
        if (updated.references != before.references || session.screen.referenceUnavailable) {
            previous = null
            quote = null
            if (accepted != null) publish(session, accepted)
        }
    }

    fun reply(session: HostedSession, reference: MessageReference) {
        val selection = reference.heartbeatSelection(session.messages)?.hostedReplySource()
        val existing = session.drafts.value.references?.reply?.resolveSource(session.messages)
        if (selection != null && selection != existing && canRequest(session)) {
            begin(session)
            session.dispatch(AiStudioAction.MessageReference.Reply(session.id, selection))
        }
    }

    fun quote(
        session: HostedSession,
        source: ChatDraft,
        references: List<MessageReference>,
        current: ChatDraft,
    ) {
        if (!canRequest(session)) return
        val selections = references.mapNotNull { it.heartbeatSelection(session.messages) }
        val valid = selections.size == references.size && selections.isNotEmpty()
        // A restored legacy draft might lack the line breaks added by the editor.
        if (valid && (current.text == source.text || publish(session, current))) {
            quote = current
            val insertion = hostedQuoteInsertion(current)
            begin(session)
            session.dispatch(
                AiStudioAction.MessageReference.Quote(session.id, selections, insertion.index, insertion.offset),
            )
        }
    }

    private fun canRequest(session: HostedSession) =
        session.drafts.value.chatId == session.id && !awaitingReference

    private fun begin(session: HostedSession) {
        if (session.screen.referenceUnavailable) {
            session.dispatch(AiStudioAction.MessageReference.DismissUnavailable(session.id))
        }
        previous = session.drafts.value
    }
}

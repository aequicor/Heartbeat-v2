package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraDraftReferences
import ru.aequicor.uikit.chat.ChatDraft

internal class HostedEditorSnapshot(
    val source: ChatDraft,
    val accepted: ChatDraft?,
    val current: ChatDraft,
)

@Composable
internal fun rememberHostedDraft(
    session: HostedSession,
    edits: HostedDraftEdits,
): HostedEditorSnapshot {
    val draft = session.draft
    val messages = session.messages
    val attachments = session.screen.attachments
    val quotes = draft.references?.nodes.orEmpty()
        .filterIsInstance<AuroraDraftReferences.Part.Quote>().map { it.reference }
    val quoteLocations = quotes.map { it.resolveSource(messages) }
    val mappedQuotes = remember(quotes, quoteLocations) { quotes.map { it.hostedReference(messages) } }
    val reply = draft.references?.reply
    val mappedReply = remember(reply, reply?.resolveSource(messages)) { reply?.hostedReference(messages) }
    val files = remember(attachments, draft.replacesFailedMessage) {
        attachments.map { it.hostedFile(editableCatalog = draft.replacesFailedMessage) }
    }
    val projection = remember(draft, mappedQuotes, mappedReply, files) {
        draft.hostedDraft(messages, attachments, mappedQuotes, mappedReply, files)
    }
    val accepted = remember(edits.quote, projection) { edits.quote?.acceptHostedQuotes(projection) }
    val editor = remember(accepted, projection) {
        HostedEditorSnapshot(projection, accepted, accepted ?: projection.withHostedQuoteRows())
    }
    SideEffect {
        edits.history.remember(mappedQuotes, quotes)
        edits.accept(session, editor.accepted)
    }
    return editor
}

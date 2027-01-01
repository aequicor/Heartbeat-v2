package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraDraftReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraMessageReference
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.QuoteMarker

/** Convert the editor buffer back to its original structured objects, without flattening quotes. */
internal fun hostedDraftActions(
    chatId: String,
    previous: Screen.Draft,
    next: ChatDraft,
    messages: List<Screen.Message>,
    history: HostedQuoteHistory<AuroraMessageReference>? = null,
): List<AiStudioAction> {
    val original = previous.references?.nodes.orEmpty().filterIsInstance<AuroraDraftReferences.Part.Quote>()
        .map { it.reference }.toMutableList()
    val parts = mutableListOf<AuroraDraftReferences.Part>()
    val chunks = next.text.split(QuoteMarker)
    for (index in chunks.indices) {
        parts += AuroraDraftReferences.Part.Text(chunks[index])
        if (index < next.quotes.size) {
            val quote = next.quotes[index]
            val known = history?.resolve(quote)
            val match = if (known != null) original.indexOf(known) else original.indexOfFirst {
                it.hostedReference(messages, includePreviews = false).sameHostedSource(quote)
            }
            val source = if (match >= 0) original.removeAt(match) else known ?: return listOf()
            parts += AuroraDraftReferences.Part.Quote(source)
        }
    }
    return buildList {
        add(AiStudioAction.MessageReference.EditContent(chatId, parts))
        add(AiStudioAction.SelectDraftText(chatId, next.selection.start, next.selection.end))
        if (previous.references?.reply != null && next.replyTo == null) {
            add(AiStudioAction.MessageReference.DeleteReply(chatId))
        }
        if (previous.editingMessageId != null && next.editingId == null) add(AiStudioAction.CancelMessageEdit)
    }
}

/** A UI insertion position is expressed in the same one-object-per-quote coordinate space. */
internal fun hostedQuoteInsertion(draft: ChatDraft): HostedQuotePosition {
    val before = draft.text.take(draft.selection.min)
    val quoteCount = before.count { it == QuoteMarker }
    return HostedQuotePosition(quoteCount * 2, before.substringAfterLast(QuoteMarker).length)
}

internal fun hostedReferences(state: Screen, draft: Screen.Draft): List<AuroraMessageReference> = buildList {
    fun addReferences(refs: AuroraDraftReferences?) {
        refs?.reply?.let(::add)
        refs?.nodes?.filterIsInstance<AuroraDraftReferences.Part.Quote>()?.forEach { add(it.reference) }
    }
    addReferences(draft.references)
    state.messages.filterIsInstance<Screen.User>().forEach { addReferences(it.references) }
}

internal fun findHostedReference(
    reference: MessageReference,
    state: Screen,
    draft: Screen.Draft,
): AuroraMessageReference? {
    val messages = listOfNotNull(state.live) + state.messages
    return hostedReferences(state, draft).firstOrNull { it.hostedReference(messages, includePreviews = false)
        .sameHostedSource(reference) }
}

/** Bitmap instances are decoded on demand and are not part of reference identity. */
internal fun MessageReference.sameHostedSource(other: MessageReference): Boolean {
    val sameIdentity = if (sourceRevision != null && other.sourceRevision != null) {
        sourceRevision == other.sourceRevision
    } else sourceId != null && sourceId == other.sourceId
    return sameIdentity && target == other.target && text == other.text && author == other.author &&
        format == other.format && fragments == other.fragments &&
        files.map { Triple(it.name, it.mime, it.size) } == other.files.map { Triple(it.name, it.mime, it.size) }
}

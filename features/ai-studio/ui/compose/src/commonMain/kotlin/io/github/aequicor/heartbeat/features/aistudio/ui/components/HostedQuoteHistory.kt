package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.QuoteMarker

private const val MaxSnapshots = 101

/**
 * The host owns the snapshots. Undo/redo restores the same MessageReference instances
 * even after the corresponding parts have disappeared from the latest host draft.
 * Never authorize a reference reconstructed from clipboard text or matching metadata.
 */
internal class HostedQuoteHistory<Source : Any> {
    private val entries = ArrayDeque<List<Pair<MessageReference, Source>>>()
    private var last: List<MessageReference>? = null

    fun remember(references: List<MessageReference>, sources: List<Source>) {
        if (references === last || references.isEmpty()) return
        require(references.size == sources.size)
        last = references
        // The editor retains 100 edits plus the current draft.
        if (entries.size == MaxSnapshots) entries.removeFirst()
        entries.addLast(references.zip(sources))
    }

    fun resolve(reference: MessageReference): Source? {
        for (index in entries.indices.reversed()) {
            val known = entries[index].firstOrNull { it.first === reference }
            if (known != null) return known.second
        }
        return null
    }

    fun clear() {
        entries.clear()
        last = null
    }
}

/**
 * The Store inserts verified objects at one point. Apply those objects to the original
 * selection as one editor edit. The Store may have merged contiguous source fragments.
 */
internal fun ChatDraft.acceptHostedQuotes(received: ChatDraft): ChatDraft? {
    val count = received.quotes.size - quotes.size
    if (editingId != received.editingId || count <= 0) return null
    val at = selection.min
    val expected = text.replaceRange(at, at, QuoteMarker.toString().repeat(count))
    val first = text.take(at).count { it == QuoteMarker }
    val sameSources = quotes.indices.all { index ->
        val actual = if (index < first) index else index + count
        quotes[index].sameHostedSource(received.quotes[actual])
    }
    return if (received.text == expected && sameSources) {
        val inserted = received.quotes.subList(first, first + count)
        quoteAll(inserted).copy(files = received.files, replyTo = received.replyTo)
    } else null
}

private fun needsBoundary(left: Char, right: Char): Boolean {
    val adjacent = left == QuoteMarker || right == QuoteMarker
    return adjacent && left !in "\n\r" && right !in "\n\r"
}

/** Older drafts may store adjacent markers or text without a line break.
 * Translate both UTF-16 selection ends independently, preserving the anchor. */
internal fun ChatDraft.withHostedQuoteRows(): ChatDraft {
    if (quotes.isEmpty()) return this
    var start = selection.start
    var end = selection.end
    var previous = 0
    val result = StringBuilder()
    for (index in 1 until text.length) {
        val left = text[index - 1]
        if (needsBoundary(left, text[index])) {
            result.append(text, previous, index).append('\n')
            previous = index
            if (selection.start > index || selection.start == index && left != QuoteMarker) start++
            if (selection.end > index || selection.end == index && left != QuoteMarker) end++
        }
    }
    return if (previous == 0) this else copy(
        text = result.append(text, previous, text.length).toString(),
        selection = TextRange(start, end),
    )
}

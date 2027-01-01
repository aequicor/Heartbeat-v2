package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyHistoryContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ArchiveReveal(
    val initialOffset: Int,
    val reserveSpace: Boolean,
    private val onPlaced: () -> Unit,
) {
    var isPlaced by mutableStateOf(false)
        private set

    fun markPlaced() {
        if (isPlaced) return
        isPlaced = true
        onPlaced()
    }
}

internal val Reply.hasFiles: Boolean get() = result != null || artifacts.isNotEmpty()

@Composable
internal fun completedAnswer(history: ReplyHistoryContent, text: String): AnswerFrame {
    val monospace = auroraCodeFontFamily()
    val ink = currentAuroraRichInk()
    val cache = LocalAuroraCompletedDocuments.current
    val initial = remember(history, text, monospace, cache, ink) {
        // Promoted interim results already have styled Markdown in this viewport.
        val promoted = cache?.findWorkResult(text, monospace, ink)
        if (promoted != null) {
            return@remember AnswerFrame(promoted.first, text, streaming = false, prepared = promoted.second)
        }
        val available = history.available
        val prepared = available?.let { cache?.find(history, it, monospace, ink) }
        val preparing = available?.plainText == null && prepared == null
        AnswerFrame(available, text, streaming = false, preparing = preparing, prepared = prepared)
    }
    if (initial.prepared != null) return initial
    val frame by produceState(initial, history, monospace, cache, ink) {
        val (document, styled) = prepareCompletedDocument(history, monospace, ink)
        if (styled != null && text.length <= MaxCachedReplyLength) cache?.store(history, document, styled)
        value = AnswerFrame(document, text, streaming = false, prepared = styled)
    }
    return frame
}

internal val LocalAuroraCompletedDocuments = staticCompositionLocalOf<AuroraCompletedDocuments?> { null }

/** Keeps styled Markdown across lazy row disposal, within the lifetime of one history viewport. */
internal class AuroraCompletedDocuments {
    private val documents = LinkedHashMap<ReplyHistoryContent, Entry>()
    private val workResults = LinkedHashMap<String, Entry>()

    fun findWorkResult(
        source: String, monospace: FontFamily, ink: AuroraRichInk = MessageRichInk,
    ): Pair<ReplyDocument, PreparedDocument>? = workResults[source]
        ?.takeIf { it.styled.monospace == monospace && it.styled.ink == ink }?.let { it.document to it.styled }

    fun storeWorkResult(source: String, document: ReplyDocument, styled: PreparedDocument) {
        workResults[source] = Entry(document, styled)
        if (workResults.size > MaxCachedReplies) workResults.remove(workResults.keys.first())
    }

    fun find(
        history: ReplyHistoryContent, document: ReplyDocument, monospace: FontFamily,
        ink: AuroraRichInk = MessageRichInk,
    ): PreparedDocument? = documents[history]
        ?.takeIf { it.document === document && it.styled.monospace == monospace && it.styled.ink == ink }?.styled

    fun store(history: ReplyHistoryContent, document: ReplyDocument, styled: PreparedDocument) {
        documents[history] = Entry(document, styled)
        if (documents.size > MaxCachedReplies) documents.remove(documents.keys.first())
    }

    suspend fun prepareInitial(replies: List<ReplyHistoryContent>, monospace: FontFamily) {
        for (history in replies) {
            val available = history.available
            if (available != null && (available.plainText != null || find(history, available, monospace) != null)) continue
            val (document, styled) = prepareCompletedDocument(history, monospace)
            if (styled != null) store(history, document, styled)
        }
    }

    private class Entry(val document: ReplyDocument, val styled: PreparedDocument)
}

internal const val MaxCachedReplies = 24

internal const val MaxCachedReplyLength = 32_768

@Suppress("InjectDispatcher") // The history viewport owns background Markdown preparation.
private suspend fun prepareCompletedDocument(
    history: ReplyHistoryContent, monospace: FontFamily, ink: AuroraRichInk = MessageRichInk,
) =
    withContext(Dispatchers.Default) {
        val document = history.document()
        val styled = if (document.plainText == null) document.prepareRichDocument(monospace, ink = ink) else null
        document to styled
    }

internal class AnswerFrame(
    val document: ReplyDocument?,
    val text: String,
    val streaming: Boolean,
    val preparing: Boolean = false,
    val prepared: PreparedDocument? = null,
) {
    val isRich: Boolean get() = document != null && document.plainText == null
}

internal class DisplayedReplyRevision<T>(var value: T)

/** Keep the displayed text and its native selection coordinates aligned until the selection clears. */
@Composable
internal fun <T> keepSelectedReplyRevision(
    latest: T,
    selection: SelectionState,
    mergeSelected: (displayed: T, incoming: T) -> T = { displayed, _ -> displayed },
): T {
    val revision = remember(selection) { DisplayedReplyRevision(latest) }
    val selected by remember(selection) { derivedStateOf { selection.selectedTexts.isNotEmpty() } }
    val visible = if (selected) mergeSelected(revision.value, latest) else latest
    SideEffect { revision.value = visible }
    return visible
}

@Composable
internal expect fun AuroraStreamingPlainText(
    text: String,
    selection: SelectionState,
    onTextLayout: (TextLayoutResult) -> Unit,
    modifier: Modifier = Modifier,
)

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyHistoryContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

/** Uses the selection container of the surrounding detail or file viewer. */
@Composable
@Suppress("InjectDispatcher") // The displayed revision owns one background pass for parsing and styling.
internal fun AuroraMarkdownContent(
    source: String,
    content: ReplyHistoryContent?,
    selection: SelectionState,
    style: TextStyle,
    touch: Boolean,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    sizeWorkResult: Boolean = false,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    htmlEmbeds: Map<Int, @Composable () -> Unit> = emptyMap(),
    textInsets: PaddingValues? = null,
) {
    val monospace = auroraCodeFontFamily()
    val ink = currentAuroraRichInk()
    var prepared by remember { mutableStateOf<MarkdownRevision?>(null) }
    LaunchedEffect(content, monospace, ink) {
        val previous = prepared?.document?.takeIf { it.monospace == monospace && it.ink == ink }?.blocks.orEmpty()
        prepared = if (content == null) null else withContext(Dispatchers.Default) {
            val parsed = content.document()
            val plain = parsed.plainText
            if (plain != null) MarkdownRevision(source, plain)
            else MarkdownRevision(source, null, parsed.prepareRichDocument(monospace, previous, ink))
        }
    }
    val ready = remember(prepared, source, content) {
        prepared?.takeIf { source.startsWith(it.source) }
            ?: MarkdownRevision(source, source.takeIf { content == null })
    }
    if (sizeWorkResult && source.length <= MaxCachedReplyLength) {
        val cache = LocalAuroraCompletedDocuments.current
        val parsed = content?.available
        val styled = prepared?.takeIf { it.source == source }?.document
        if (cache != null && parsed != null && styled != null) {
            SideEffect { cache.storeWorkResult(source, parsed, styled) }
        }
    }
    val displayed = keepSelectedReplyRevision(ready, selection) { previous, incoming ->
        if (previous.document != null && incoming.document != null && incoming.source.startsWith(previous.source)) {
            incoming
        } else previous
    }
    // Work-result Markdown can still change when its reveal is marked final.
    val blocks = selectedPreparedDocument(displayed.document, selection, preserveWhenFinal = true)?.blocks
    val resultWidth = if (sizeWorkResult) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val limit = if (touch) AuroraLayout.AgentText else AuroraLayout.DesktopAgentText
        val preferred = remember(blocks, measurer, density, style, touch) {
            with(density) {
                if (blocks == null) Dp.Hairline
                else measurer.workResultWidth(blocks, style, touch, limit.roundToPx(), AuroraLayout.ContentInset.roundToPx())
                    .toDp()
            }
        }
        // Rich blocks can contain lazy viewports that cannot answer intrinsic measurements.
        // Use the measured Markdown text as the contribution to the chat bubble's width.
        Modifier.widthIn(min = preferred).then(WorkMarkdownIntrinsicSize)
    } else Modifier
    val bounds = modifier.then(resultWidth)
    val textBounds = if (textInsets != null) modifier.padding(textInsets) else modifier
    when {
        blocks != null -> Box(bounds) {
            AuroraDocumentBlocks(
                blocks, touch, streaming, Dp.Hairline, bodyStyle = style,
                measureTimestampTail = onTextLayout != null && !sizeWorkResult, htmlEmbeds = htmlEmbeds,
                textInsets = textInsets,
            )
        }
        displayed.text == "" && source.isNotEmpty() -> Unit
        displayed.text != null -> if (onTextLayout == null) AuroraReplyText(displayed.text, textBounds, style)
        else AuroraTimestampParagraph(remember(displayed.text) { PromptLinkTransformation(displayed.text).rendered },
            textBounds, style, onTextLayout)
        else -> DisableSelection {
            AuroraPreparingReply(if (textInsets != null) bounds.padding(textInsets) else bounds)
        }
    }
}

private class MarkdownRevision(val source: String, plain: String?, val document: PreparedDocument? = null) {

    val text = plain?.withoutTrailingBlankLines()
}

// The Markdown parser excludes trailing paragraph separators from its blocks. Give literal paragraphs
// the same bounds, retaining internal breaks and the source used for copying and reference offsets.
internal fun String.withoutTrailingBlankLines(): String {
    var end = length
    for (index in indices.reversed()) {
        when (this[index]) {
            '\r', '\n' -> end = index
            ' ', '\t' -> Unit
            else -> break
        }
    }
    return substring(0, end)
}

private fun TextMeasurer.workResultWidth(
    blocks: List<PreparedBlock>,
    style: TextStyle,
    touch: Boolean,
    limit: Int,
    indent: Int,
): Int {
    var preferred = 0
    for (block in blocks) {
        val width = when (val source = block.source) {
            is ReplyBlock.Heading -> {
                val (size, line) = auroraHeadingSize(source.level, style.fontSize.value, touch)
                measure(
                    block.text, style.copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight.SemiBold),
                    softWrap = false, constraints = Constraints(maxWidth = limit),
                ).size.width
            }
            is ReplyBlock.Paragraph ->
                measure(block.text, style, softWrap = false, constraints = Constraints(maxWidth = limit)).size.width
            is ReplyBlock.Quote, is ReplyBlock.ListBlock ->
                indent + (block.children.maxOfOrNull { workResultWidth(it, style, touch, limit, indent) } ?: 0)
            is ReplyBlock.Code, is ReplyBlock.Table, is ReplyBlock.Diagram -> limit
            is ReplyBlock.Rule -> 0
        }
        preferred = maxOf(width, preferred)
        if (preferred >= limit) return limit
    }
    return preferred
}

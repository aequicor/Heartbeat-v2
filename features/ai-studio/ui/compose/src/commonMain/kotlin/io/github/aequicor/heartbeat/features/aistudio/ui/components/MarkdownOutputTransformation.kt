@file:Suppress("TooManyFunctions")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.LocalPromptLink
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline

/**
 * Replaces (or styles) a Markdown construct while keeping the source in the field.
 *
 * [construct] is the source range to replace with [text]. When [styleRange] is set, [style] is
 * applied to that source range instead of the replacement. [reveal] is the range that shows the
 * raw Markdown when the caret is inside it.
 */
internal data class MarkdownDecoration(
    val construct: IntRange,
    val text: String,
    val style: SpanStyle? = null,
    val styleRange: IntRange? = null,
    val reveal: IntRange = construct,
    val link: Boolean = false,
)

internal fun ReplyDocument.markdownDecorations(
    source: String,
    headingStyle: (Int) -> SpanStyle = { SpanStyle(fontWeight = FontWeight.SemiBold) },
    codeFont: FontFamily = FontFamily.Monospace,
): List<MarkdownDecoration> {
    val grouped = linkedMapOf<IntRange, MutableList<ReplyInline>>()
    val snippets = LocalPromptLink.findInComposer(source).filter(LocalPromptLink::snippet)
        .associateBy(LocalPromptLink::range)
    collectInlines(blocks).forEach { inline ->
        val construct = inline.constructRange ?: return@forEach
        grouped.getOrPut(construct) { mutableListOf() } += inline
    }
    val inlineDecorations = grouped.mapNotNull { (construct, inlines) ->
        snippets[construct]?.let { return@mapNotNull it.promptLinkDecoration() }
        val text = inlines.joinToString("") { it.text }
        text.takeIf(String::isNotEmpty)?.let {
            val link = inlines.any { inline -> inline.url != null || inline.attachmentReference }
            MarkdownDecoration(
                construct = construct,
                text = if (link) "$LinkChipLead$text" else text,
                style = inlines.combinedStyle(codeFont),
                link = link,
            )
        }
    }
    val blockDecorations = mutableListOf<MarkdownDecoration>()
    collectBlockDecorations(blocks, source, headingStyle, codeFont, blockDecorations)
    return (inlineDecorations + blockDecorations).sortedBy { it.construct.first }
}

/** Prompt-link chips available without a parsed preview, so they survive typing and bootstrap. */
internal fun promptLinkDecorations(source: String): List<MarkdownDecoration> =
    LocalPromptLink.findInComposer(source).map(LocalPromptLink::promptLinkDecoration).toList()

private fun LocalPromptLink.promptLinkDecoration() = MarkdownDecoration(
    construct = range,
    text = "$LinkChipLead$label",
    style = SpanStyle(fontWeight = FontWeight.Medium, color = AuroraColors.DesktopPrimaryAction),
    link = true,
)

private fun collectInlines(blocks: List<ReplyBlock>): List<ReplyInline> = blocks.flatMap { block ->
    when (block) {
        is ReplyBlock.Paragraph -> block.lines.flatten()
        is ReplyBlock.Heading -> block.text
        is ReplyBlock.Quote -> collectInlines(block.blocks)
        is ReplyBlock.ListBlock -> collectInlines(block.items.flatten())
        is ReplyBlock.Table -> block.header.flatten() + block.rows.flatten().flatten()
        is ReplyBlock.Code, is ReplyBlock.Diagram, is ReplyBlock.Rule -> listOf()
    }
}

private fun collectBlockDecorations(
    blocks: List<ReplyBlock>,
    source: String,
    headingStyle: (Int) -> SpanStyle,
    codeFont: FontFamily,
    out: MutableList<MarkdownDecoration>,
) {
    blocks.forEach { block ->
        when (block) {
            is ReplyBlock.Heading -> headingDecoration(block, source, headingStyle)?.let(out::add)
            is ReplyBlock.ListBlock -> {
                listDecorations(block, source, out)
                block.items.forEach { collectBlockDecorations(it, source, headingStyle, codeFont, out) }
            }
            is ReplyBlock.Quote -> collectBlockDecorations(block.blocks, source, headingStyle, codeFont, out)
            is ReplyBlock.Code -> codeDecorations(block, codeFont, out)
            is ReplyBlock.Table -> tableDecoration(block, codeFont)?.let(out::add)
            is ReplyBlock.Paragraph, is ReplyBlock.Diagram, is ReplyBlock.Rule -> Unit
        }
    }
}

@Suppress("ReturnCount")
private fun headingDecoration(
    block: ReplyBlock.Heading,
    source: String,
    headingStyle: (Int) -> SpanStyle,
): MarkdownDecoration? {
    val marker = block.markerRange
        ?.takeIf { !it.isEmpty() && it.first in source.indices && it.last < source.length } ?: return null
    val reveal = block.revealRange ?: return null
    val first = block.text.firstOrNull()?.originalRange?.first ?: return null
    val last = block.text.lastOrNull()?.originalRange?.last ?: return null
    if (first > last || last !in source.indices) return null
    return MarkdownDecoration(
        construct = marker,
        text = "",
        style = headingStyle(block.level),
        styleRange = first..last,
        reveal = reveal,
    )
}

private fun listDecorations(
    block: ReplyBlock.ListBlock,
    source: String,
    out: MutableList<MarkdownDecoration>,
) {
    block.itemMarkers.forEachIndexed { index, item ->
        if (item == null) return@forEachIndexed
        val marker = item.markerRange
        if (marker.first !in source.indices || marker.last >= source.length || marker.first > marker.last) {
            return@forEachIndexed
        }
        val text = source.substring(marker.first, marker.last + 1)
        val trimmed = text.trimStart()
        if (!isListMarker(trimmed)) return@forEachIndexed
        val leading = text.takeWhile { it == ' ' || it == '\t' }
        val checked = block.checked.getOrNull(index)
        val symbol = when {
            checked != null -> if (checked) "☑ " else "☐ "
            block.ordered -> trimmed
            else -> "• "
        }
        val replacement = (leading + symbol).padEnd(text.length).take(text.length)
        out += MarkdownDecoration(
            construct = marker,
            text = replacement,
            style = SpanStyle(fontWeight = FontWeight.SemiBold),
            reveal = item.revealRange,
        )
    }
}

private fun isListMarker(marker: String): Boolean =
    marker.startsWith("- ") || marker.startsWith("* ") || marker.startsWith("+ ") ||
        marker.firstOrNull()?.isDigit() == true

@Suppress("ReturnCount")
private fun codeDecorations(block: ReplyBlock.Code, codeFont: FontFamily, out: MutableList<MarkdownDecoration>) {
    val opening = block.openingFence ?: return
    val reveal = block.revealRange ?: return
    val content = block.contentRange
    val style = SpanStyle(fontFamily = codeFont)
    out += MarkdownDecoration(
        construct = opening,
        text = " ".repeat(opening.last - opening.first + 1),
        style = style.takeIf { content != null && !content.isEmpty() },
        styleRange = content?.takeIf { !it.isEmpty() },
        reveal = reveal,
    )
    val closing = block.closingFence ?: return
    out += MarkdownDecoration(
        construct = closing,
        text = " ".repeat(closing.last - closing.first + 1),
        reveal = reveal,
    )
}

private fun tableDecoration(block: ReplyBlock.Table, codeFont: FontFamily): MarkdownDecoration? {
    val range = block.sourceRange?.takeIf { !it.isEmpty() } ?: return null
    return MarkdownDecoration(
        construct = range.first until range.first,
        text = "",
        style = SpanStyle(fontFamily = codeFont),
        styleRange = range,
        reveal = range,
    )
}

private fun List<ReplyInline>.combinedStyle(codeFont: FontFamily): SpanStyle? {
    val bold = any { it.bold }
    val italic = any { it.italic }
    val strike = any { it.strike }
    val code = any { it.code }
    val link = any { it.url != null || it.attachmentReference }
    if (listOf(bold, italic, strike, code, link).none { it }) return null
    val decorations = buildList {
        if (link) add(TextDecoration.Underline)
        if (strike) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        fontWeight = if (bold) FontWeight.SemiBold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        fontFamily = if (code) codeFont else null,
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
        color = if (link) AuroraColors.DesktopPrimaryAction else Color.Unspecified,
    )
}

/**
 * Applies [decorations] to the field output, hiding every construct the caret has left.
 *
 * The visible set, the source-to-display offset table and the displayed text are rebuilt only
 * when the caret moves to a different position, so a keystroke costs one linear pass.
 */
internal class MarkdownOutputTransformation(
    private val decorations: List<MarkdownDecoration>,
    private val source: String,
) : OutputTransformation {

    private var preparedCursor = -1
    private var visible: List<MarkdownDecoration> = listOf()
    private var constructStarts = IntArray(0)
    private var shifts = IntArray(1)
    private var display: String = source

    override fun TextFieldBuffer.transformOutput() {
        if (!asCharSequence().contentEquals(source)) return
        prepare(selection.end)
        for (index in visible.indices.reversed()) {
            val decoration = visible[index]
            replace(decoration.construct.first, decoration.construct.last + 1, decoration.text)
            val style = decoration.style ?: continue
            val styleRange = decoration.styleRange
            if (styleRange != null) {
                val start = displayOffset(styleRange.first, selection.end)
                val end = displayOffset(styleRange.last + 1, selection.end).coerceAtMost(length)
                if (start < end) addStyle(style, start, end)
            } else if (decoration.text.isNotEmpty()) {
                addStyle(style, decoration.construct.first, decoration.construct.first + decoration.text.length)
            }
        }
    }

    /** The text this transformation produces for [cursor], used to reject a stale layout. */
    fun displayText(cursor: Int): String {
        prepare(cursor)
        return display
    }

    /** Display ranges of prompt-link chips, used by the field decoration. */
    fun displayLinks(cursor: Int): List<TextRange> {
        prepare(cursor)
        return visible.filter { it.link && it.text.isNotEmpty() }.mapNotNull { decoration ->
            val start = displayOffset(decoration.construct.first, cursor)
            val end = (start + decoration.text.length).coerceAtMost(display.length)
            if (start < end) TextRange(start, end) else null
        }
    }

    /** Source range of the link chip that starts at [offset], for atomic deletion and caret jumps. */
    fun linkStartingAt(offset: Int): IntRange? =
        decorations.firstOrNull { it.link && it.construct.first == offset }?.construct

    /** Source range of the link chip that ends at [offset], for atomic deletion and caret jumps. */
    fun linkEndingAt(offset: Int): IntRange? =
        decorations.firstOrNull { it.link && it.construct.last + 1 == offset }?.construct

    /** Maps a source offset to the transformed text, matching the reveal rule of [transformOutput]. */
    fun displayOffset(sourceOffset: Int, cursor: Int): Int {
        prepare(cursor)
        var low = 0
        var high = visible.size
        while (low < high) {
            val mid = (low + high) / 2
            if (constructStarts[mid] < sourceOffset) low = mid + 1 else high = mid
        }
        val index = low - 1
        if (index < 0) return sourceOffset
        val decoration = visible[index]
        return if (sourceOffset <= decoration.construct.last + 1) {
            decoration.construct.first - shifts[index]
        } else {
            sourceOffset - shifts[index + 1]
        }
    }

    private fun prepare(cursor: Int) {
        if (cursor == preparedCursor) return
        preparedCursor = cursor
        visible = hidden(cursor)
        constructStarts = IntArray(visible.size) { visible[it].construct.first }
        shifts = IntArray(visible.size + 1)
        visible.forEachIndexed { index, decoration ->
            shifts[index + 1] = shifts[index] + decoration.construct.length - decoration.text.length
        }
        var result = source
        for (decoration in visible.asReversed()) {
            result = result.replaceRange(decoration.construct.first, decoration.construct.last + 1, decoration.text)
        }
        display = result
    }

    private fun hidden(cursor: Int): List<MarkdownDecoration> {
        val selected = mutableListOf<MarkdownDecoration>()
        for (decoration in decorations) {
            val revealed = cursor in decoration.reveal
            if (!revealed && selected.none { it.overlaps(decoration) }) selected += decoration
        }
        return selected
    }
}

private val IntRange.length: Int get() = last - first + 1

private fun MarkdownDecoration.overlaps(other: MarkdownDecoration): Boolean =
    construct.first <= other.construct.last && other.construct.first <= construct.last

private const val LinkChipLead = "\u2003\u2003"

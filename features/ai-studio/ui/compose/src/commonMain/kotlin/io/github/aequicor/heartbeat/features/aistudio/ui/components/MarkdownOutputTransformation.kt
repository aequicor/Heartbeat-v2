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
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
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

internal fun ReplyDocument.markdownDecorations(source: String): List<MarkdownDecoration> {
    val grouped = linkedMapOf<IntRange, MutableList<ReplyInline>>()
    collectInlines(blocks).forEach { inline ->
        val construct = inline.constructRange ?: return@forEach
        grouped.getOrPut(construct) { mutableListOf() } += inline
    }
    val inlineDecorations = grouped.mapNotNull { (construct, inlines) ->
        val text = inlines.joinToString("") { it.text }
        text.takeIf(String::isNotEmpty)?.let {
            val link = inlines.any { inline -> inline.url != null || inline.attachmentReference }
            MarkdownDecoration(
                construct = construct,
                text = if (link) "$LinkChipLead$text" else text,
                style = inlines.combinedStyle(),
                link = link,
            )
        }
    }
    val blockDecorations = mutableListOf<MarkdownDecoration>()
    collectBlockDecorations(blocks, source, blockDecorations)
    return (inlineDecorations + blockDecorations).sortedBy { it.construct.first }
}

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
    out: MutableList<MarkdownDecoration>,
) {
    blocks.forEach { block ->
        when (block) {
            is ReplyBlock.Heading -> headingDecoration(block, source)?.let(out::add)
            is ReplyBlock.ListBlock -> {
                listDecorations(block, source, out)
                block.items.forEach { collectBlockDecorations(it, source, out) }
            }
            is ReplyBlock.Quote -> collectBlockDecorations(block.blocks, source, out)
            is ReplyBlock.Code -> codeDecorations(block, source, out)
            is ReplyBlock.Table -> tableDecoration(block, source)?.let(out::add)
            is ReplyBlock.Paragraph, is ReplyBlock.Diagram, is ReplyBlock.Rule -> Unit
        }
    }
}

@Suppress("ReturnCount")
private fun headingDecoration(block: ReplyBlock.Heading, source: String): MarkdownDecoration? {
    val first = block.text.firstOrNull()?.originalRange?.first ?: return null
    val last = block.text.lastOrNull()?.originalRange?.last ?: return null
    if (first !in source.indices || last !in source.indices || first > last) return null
    val start = block.id.coerceIn(0, source.length)
    val style = SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = headingSizes[block.level.coerceIn(1, 4) - 1])
    val content = first..last
    val prefix = source.substring(start, first.coerceAtMost(source.length))
    return if ('#' in prefix) {
        atxHeading(start, first, content, style, source)
    } else {
        setextHeading(start, last, content, style, source)
    }
}

@Suppress("ReturnCount")
private fun atxHeading(
    start: Int,
    first: Int,
    content: IntRange,
    style: SpanStyle,
    source: String,
): MarkdownDecoration? {
    val marker = start until first
    if (marker.isEmpty()) return null
    val lineEnd = source.indexOf('\n', start).let { if (it < 0) source.length else it }
    return MarkdownDecoration(
        construct = marker,
        text = " ".repeat(marker.length),
        style = style,
        styleRange = content,
        reveal = start..lineEnd,
    )
}

@Suppress("ReturnCount")
private fun setextHeading(
    start: Int,
    last: Int,
    content: IntRange,
    style: SpanStyle,
    source: String,
): MarkdownDecoration? {
    val lineEnd = source.indexOf('\n', last + 1).let { if (it < 0) return null else it + 1 }
    val underlineEnd = source.indexOf('\n', lineEnd).let { if (it < 0) source.length else it }
    val marker = lineEnd until underlineEnd
    if (marker.isEmpty()) return null
    return MarkdownDecoration(
        construct = marker,
        text = " ".repeat(marker.length),
        style = style,
        styleRange = content,
        reveal = start until underlineEnd,
    )
}

private fun listDecorations(
    block: ReplyBlock.ListBlock,
    source: String,
    out: MutableList<MarkdownDecoration>,
) {
    block.items.forEachIndexed { index, item ->
        val first = item.firstOrNull() ?: return@forEachIndexed
        val contentStart = first.id.coerceIn(0, source.length)
        val lineStart = source.lastIndexOf('\n', contentStart - 1).let { if (it < 0) 0 else it + 1 }
        val marker = source.substring(lineStart, contentStart)
        val trimmed = marker.trimStart()
        if (!isListMarker(trimmed)) return@forEachIndexed
        val leading = marker.takeWhile { it == ' ' || it == '\t' }
        val checked = block.checked.getOrNull(index)
        val symbol = when {
            checked != null -> if (checked) "☑ " else "☐ "
            block.ordered -> trimmed
            else -> "• "
        }
        val replacement = (leading + symbol).padEnd(marker.length).take(marker.length)
        val lineEnd = source.indexOf('\n', contentStart).let { if (it < 0) source.length else it }
        out += MarkdownDecoration(
            construct = lineStart until contentStart,
            text = replacement,
            style = SpanStyle(fontWeight = FontWeight.SemiBold),
            reveal = lineStart..lineEnd,
        )
    }
}

private fun isListMarker(marker: String): Boolean =
    marker.startsWith("- ") || marker.startsWith("* ") || marker.startsWith("+ ") ||
        marker.firstOrNull()?.isDigit() == true

private fun codeDecorations(block: ReplyBlock.Code, source: String, out: MutableList<MarkdownDecoration>) {
    val start = block.id.coerceIn(0, source.length)
    val openEnd = source.indexOf('\n', start).let { if (it < 0) source.length else it }
    val fence = source.substring(start, openEnd).trimStart().takeWhile { it == '`' || it == '~' }
    if (fence.isEmpty()) return
    val codeStart = (openEnd + 1).coerceAtMost(source.length)
    val closeStart = closingFence(source, codeStart, fence)
    val closeEnd = closeStart?.let { source.indexOf('\n', it).let { end -> if (end < 0) source.length else end } }
    val blockEnd = closeEnd?.plus(1)?.coerceAtMost(source.length) ?: source.length
    val style = SpanStyle(fontFamily = FontFamily.Monospace)
    val content = codeStart until (closeStart ?: source.length)
    out += MarkdownDecoration(
        construct = start until openEnd,
        text = " ".repeat(openEnd - start),
        style = style.takeIf { !content.isEmpty() },
        styleRange = content.takeIf { !content.isEmpty() },
        reveal = start until blockEnd,
    )
    if (closeStart != null && closeEnd != null) {
        out += MarkdownDecoration(
            construct = closeStart until closeEnd,
            text = " ".repeat(closeEnd - closeStart),
            reveal = start until blockEnd,
        )
    }
}

private fun closingFence(source: String, from: Int, fence: String): Int? {
    var lineStart = from
    while (lineStart < source.length) {
        val lineEnd = source.indexOf('\n', lineStart).let { if (it < 0) source.length else it }
        val line = source.substring(lineStart, lineEnd).trim()
        if (line.length >= fence.length && line.all { it == fence[0] }) return lineStart
        lineStart = lineEnd + 1
    }
    return null
}

private fun tableDecoration(block: ReplyBlock.Table, source: String): MarkdownDecoration? {
    val start = block.id.coerceIn(0, source.length)
    var end = start
    repeat(2 + block.rows.size) {
        if (end >= source.length) return@repeat
        val newline = source.indexOf('\n', end)
        end = if (newline < 0) source.length else newline + 1
    }
    if (end <= start) return null
    return MarkdownDecoration(
        construct = start until start,
        text = "",
        style = SpanStyle(fontFamily = FontFamily.Monospace),
        styleRange = start until end,
        reveal = start until end,
    )
}

private fun List<ReplyInline>.combinedStyle(): SpanStyle? {
    val bold = any { it.bold }
    val italic = any { it.italic }
    val strike = any { it.strike }
    val code = any { it.code }
    val link = any { it.url != null || it.attachmentReference }
    if (listOf(bold, italic, strike, code, link).none { it }) return null
    val decorations = buildList {
        if (strike) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        fontWeight = when {
            bold -> FontWeight.SemiBold
            link -> FontWeight.Medium
            else -> null
        },
        fontStyle = if (italic) FontStyle.Italic else null,
        fontFamily = if (code) FontFamily.Monospace else null,
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
        color = if (link) AuroraColors.DesktopPrimaryAction else Color.Unspecified,
    )
}

internal class MarkdownOutputTransformation(
    private val decorations: List<MarkdownDecoration>,
    private val source: String,
) : OutputTransformation {

    override fun TextFieldBuffer.transformOutput() {
        if (asCharSequence().toString() != source) return
        val cursor = selection.end
        for (decoration in hidden(cursor).asReversed()) {
            replace(decoration.construct.first, decoration.construct.last + 1, decoration.text)
            val style = decoration.style ?: continue
            val styleRange = decoration.styleRange
            if (styleRange != null) {
                val start = displayOffset(styleRange.first, cursor)
                val end = displayOffset(styleRange.last + 1, cursor).coerceAtMost(length)
                if (start < end) addStyle(style, start, end)
            } else if (decoration.text.isNotEmpty()) {
                addStyle(style, decoration.construct.first, decoration.construct.first + decoration.text.length)
            }
        }
    }

    /** The text this transformation produces for [cursor], used to reject a stale layout. */
    fun displayText(cursor: Int): String {
        var result = source
        for (decoration in hidden(cursor).asReversed()) {
            result = result.replaceRange(
                decoration.construct.first,
                decoration.construct.last + 1,
                decoration.text,
            )
        }
        return result
    }

    /** Display ranges of prompt-link chips, used by the field decoration. */
    fun displayLinks(cursor: Int): List<TextRange> {
        val display = displayText(cursor)
        return hidden(cursor).filter { it.link && it.text.isNotEmpty() }.mapNotNull { decoration ->
            val start = displayOffset(decoration.construct.first, cursor)
            val end = (start + decoration.text.length).coerceAtMost(display.length)
            if (start < end) TextRange(start, end) else null
        }
    }

    /** Maps a source offset to the transformed text, matching the reveal rule of [transformOutput]. */
    @Suppress("LoopWithTooManyJumpStatements")
    fun displayOffset(sourceOffset: Int, cursor: Int): Int {
        var shift = 0
        for (decoration in decorations) {
            if (cursor in decoration.reveal.first..(decoration.reveal.last + 1)) continue
            val constructStart = decoration.construct.first
            if (sourceOffset <= constructStart) break
            if (sourceOffset <= decoration.construct.last + 1) return constructStart - shift
            shift += decoration.construct.length - decoration.text.length
        }
        return sourceOffset - shift
    }

    @Suppress("LoopWithTooManyJumpStatements")
    private fun hidden(cursor: Int): List<MarkdownDecoration> {
        val selected = mutableListOf<MarkdownDecoration>()
        for (decoration in decorations) {
            if (cursor in decoration.reveal.first..(decoration.reveal.last + 1)) continue
            if (selected.any { it.overlaps(decoration) }) continue
            selected += decoration
        }
        return selected
    }
}

private val IntRange.length: Int get() = last - first + 1

private fun MarkdownDecoration.overlaps(other: MarkdownDecoration): Boolean =
    construct.first <= other.construct.last && other.construct.first <= construct.last

private val headingSizes = listOf(20.sp, 18.sp, 16.sp, 15.sp)

private const val LinkChipLead = "\u2003\u2003"

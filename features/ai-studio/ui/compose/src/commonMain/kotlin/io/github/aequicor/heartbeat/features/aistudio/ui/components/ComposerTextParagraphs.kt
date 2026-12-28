package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock

internal fun String.afterLine(start: Int): Int = indexOf('\n', start).let { if (it < 0) length else it + 1 }

/** A physical row has a single paragraph style even when it belongs to a nested list. */
internal fun ComposerMarkdownGeometry.addTextParagraphs(
    source: String,
    blocks: List<ReplyBlock>,
    out: MutableList<MarkdownDecoration>,
) {
    blocks.forEachIndexed { index, block ->
        when (block) {
            is ReplyBlock.Heading -> addRow(source, block.id, heading(block.level), Layout.Space, out)
            is ReplyBlock.ListBlock -> addListRows(source, block, Dp.Hairline, out)
            is ReplyBlock.Quote -> {
                if (block.blocks.all { it is ReplyBlock.Paragraph }) {
                    addRow(source, block.id, hangingIndent(Layout.ContentInset), Layout.ContentInset, out)
                }
                block.blocks.filterIsInstance<ReplyBlock.ListBlock>().forEach {
                    addListRows(source, it, Dp.Hairline, out)
                }
            }
            is ReplyBlock.Paragraph -> {
                val following = blocks.getOrNull(index + 1) ?: return@forEachIndexed
                val next = following.id
                if (source.getOrNull(next - 1) == '\n' && source.getOrNull(next - 2) !in listOf('\n', '\r')) {
                    val gap = if (following is ReplyBlock.ListBlock) AuroraListLayout.BlockGap else Layout.ContentInset
                    out += separatorGap(next, gap)
                }
            }
            else -> Unit
        }
    }
}

private fun ComposerMarkdownGeometry.addListRows(
    source: String,
    block: ReplyBlock.ListBlock,
    indent: Dp,
    out: MutableList<MarkdownDecoration>,
    level: Int = 0,
    trailingGap: Dp = AuroraListLayout.BlockGap,
) {
    val rows = block.listRows(source)
    val column = indent + block.markerInset + listColumn(block.markerLabels(rows, level))
    block.items.forEachIndexed { index, children ->
        val marker = rows.getOrNull(index)
        val afterItem = if (index < block.items.lastIndex) AuroraListLayout.ItemGap else trailingGap
        val nestedLists = children.filterIsInstance<ReplyBlock.ListBlock>()
        if (marker != null && children.firstOrNull() !is ReplyBlock.Code) {
            val gap = if (nestedLists.isEmpty()) afterItem else AuroraListLayout.BlockGap
            val quoteWidth = if (marker.quote.isEmpty()) Dp.Hairline else Layout.ContentInset
            alignIndent(marker.start, marker.indent, indent, out)
            val style = hangingIndent(column + quoteWidth, listInset = block.markerInset)
            val extra = children.continuationLines(source, marker)
            val end = source.afterLine(extra.lastOrNull() ?: marker.line)
            addRow(source, marker.line, style, gap, out, end)
            val prefix = marker.continuation()
            for (line in extra) {
                if (source.startsWith(prefix, line)) out += source.continuationBreak(line, prefix.length)
            }
        }
        nestedLists.forEach { nested ->
            addListRows(source, nested, column, out, level + 1, afterItem)
        }
    }
}

// One visible cursor step spans both the newline and the Markdown indentation.
// Skia needs a glyph for the indent and a second one for full caret height on a
// one-character final line. Both zero-width glyphs exist only in the projection.
private fun String.continuationBreak(line: Int, prefixLength: Int): MarkdownDecoration {
    var content = line + prefixLength
    while (getOrNull(content) == ' ' || getOrNull(content) == '\t') content++
    val display = when {
        content == length -> "\n\u200B\u200B"
        content == lastIndex || content == listLineEnd(line) -> "\n\u200B"
        else -> "\n"
    }
    return MarkdownDecoration(
        construct = line - lineBreakLengthBefore(line) until content,
        text = display,
        reveal = IntRange.EMPTY,
        listBreak = true,
    )
}

private fun ComposerMarkdownGeometry.alignIndent(
    start: Int,
    whitespace: String,
    indent: Dp,
    out: MutableList<MarkdownDecoration>,
) {
    if (indent > Dp.Hairline && whitespace.isNotEmpty()) {
        out += MarkdownDecoration(
            construct = start - 1 until start - 1,
            text = "",
            style = markerGap(whitespace.dropLast(1), indent),
            styleRange = start - 1 until start,
        )
    }
}

private fun ComposerMarkdownGeometry.addRow(
    source: String,
    start: Int,
    style: ParagraphStyle,
    gap: Dp,
    out: MutableList<MarkdownDecoration>,
    end: Int = source.afterLine(start),
) {
    if (start !in source.indices || (start > 0 && source[start - 1] != '\n')) return
    out += MarkdownDecoration(start until start, "", styleRange = start until end, paragraph = style)
    if (gap > Dp.Hairline && source.getOrNull(end)?.let { it != '\n' && it != '\r' } == true) {
        out += separatorGap(end, gap)
    }
}

// Only the trailing separator carries the gap, so soft wraps retain normal leading.
private fun ComposerMarkdownGeometry.separatorGap(end: Int, gap: Dp) = MarkdownDecoration(
    construct = end - 1 until end - 1,
    text = "",
    style = bottomGap(gap),
    styleRange = end - 1 until end,
)

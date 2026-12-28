package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock

/** One table or diagram. The source interval excludes its trailing line break. */
internal data class ComposerBlock(
    val range: TextRange,
    val content: ReplyBlock,
    val source: String,
    val prefix: String,
) {
    val start get() = range.start
    val end get() = range.end
    val label get() = (content as? ReplyBlock.Diagram)?.kind?.previewFormat() ?: "Таблица"

    fun cellOffset(row: Int, column: Int): Int {
        val table = content as? ReplyBlock.Table ?: return start
        val cells = if (row == 0) table.header else table.rows.getOrNull(row - 1)
        val span = cells?.getOrNull(column)?.firstOrNull()
        val position = span?.constructRange?.first ?: span?.originalRange?.first
        return if (position != null) {
            (start + prefix.length + position - table.id).coerceIn(start, end)
        } else emptyCell(row, column)
    }

    private fun emptyCell(row: Int, column: Int): Int {
        // Empty cells have no inline source range. Count unescaped delimiters on their row.
        var offset = 0
        repeat(if (row == 0) 0 else row + 1) { offset = source.afterLine(offset) }
        val line = source.substring(offset).substringBefore('\n')
        var cell = if (line.trimStart().startsWith('|')) -1 else 0
        var index = 0
        while (cell < column && index < line.length) {
            if (line[index] == '|' && line.getOrNull(index - 1) != '\\') cell++
            index++
        }
        while (index < line.length && line[index].isWhitespace()) index++
        return start + offset + index
    }
}

internal fun addComposerBlocks(blocks: List<ReplyBlock>, source: String, out: MutableList<MarkdownDecoration>) {
    val leaves = buildList { addLeaves(blocks) }
    leaves.forEachIndexed { index, block ->
        val start = block.id
        val bound = leaves.getOrNull(index + 1)?.let { source.lastIndexOf('\n', it.id - 1) + 1 } ?: source.length
        val rawEnd = when (block) {
            is ReplyBlock.Table -> block.sourceRange?.let { it.last + 1 } ?: bound
            is ReplyBlock.Diagram -> if (block.closed) source.diagramEnd(start, bound) else bound
            is ReplyBlock.Paragraph -> {
                source.findBrokenTables(start, bound, block, out)
                return@forEachIndexed
            }
            else -> return@forEachIndexed
        }
        var end = minOf(rawEnd, source.length)
        while (end > start && source[end - 1] in "\r\n") end--
        if (end > start) {
            // The container prefix shares the first physical line with its block. Collapse
            // them together to avoid inserting a blank row or overlapping paragraph styles.
            val line = source.lastIndexOf('\n', start - 1) + 1
            out += MarkdownDecoration(
                construct = line until line, text = "", styleRange = line until end,
                reveal = start until start, block = block,
            )
        }
    }
}

private fun MutableList<ReplyBlock>.addLeaves(blocks: List<ReplyBlock>) {
    for (block in blocks) {
        when (block) {
            is ReplyBlock.Quote -> addLeaves(block.blocks)
            is ReplyBlock.ListBlock -> block.items.forEach { addLeaves(it) }
            else -> add(block)
        }
    }
}

// A diagram model omits fence offsets. The next visible block may follow hidden
// link definitions, so only the actual matching fence can terminate a preview.
private fun String.diagramEnd(start: Int, limit: Int): Int {
    var line = afterLine(start)
    val opening = substring(start, line).trimStart()
    val delimiter = opening.takeWhile { it == opening.first() }
    while (line < limit && delimiter.isNotEmpty()) {
        val next = afterLine(line)
        val raw = substring(line, next).trimEnd('\r', '\n')
        val stripped = raw.trimStart(' ', '\t', '>').trimEnd()
        if (stripped.length >= delimiter.length && stripped.all { it == delimiter.first() }) return line + raw.length
        line = next
    }
    return start
}

// An invalid separator makes the whole table ordinary paragraph content. Look for
// a pipe header and a divider-like row, without absorbing the adjacent prose.
private fun String.findBrokenTables(
    start: Int,
    end: Int,
    block: ReplyBlock.Paragraph,
    out: MutableList<MarkdownDecoration>,
) {
    if ((start until end).none { this[it] == '|' }) return
    var line = start
    while (line < end) {
        val next = afterLine(line)
        val candidate = next < end && pipeRow(line) && pipeRow(next)
        if (candidate && '-' in substring(next, afterLine(next))) {
            var tail = afterLine(next)
            while (tail < end && pipeRow(tail)) tail = afterLine(tail)
            val last = substring(line, tail).trimEnd('\n', '\r').length + line
            out += MarkdownDecoration(line until line, "", styleRange = line until last, block = block)
            line = tail
        } else line = next
    }
}

private fun String.pipeRow(start: Int): Boolean {
    val row = substring(start, afterLine(start)).trim()
    return row.startsWith('|') && row.indexOf('|', 1) > 0
}

internal fun List<MarkdownDecoration>.embeddedBlocks(
    source: String,
    window: TextRange,
    partial: Boolean = false,
): List<ComposerBlock> = mapNotNull { decoration ->
    val content = decoration.block ?: return@mapNotNull null
    val range = decoration.styleRange ?: return@mapNotNull null
    if (range.first >= window.end || range.last < window.start) return@mapNotNull null
    if (!partial && (range.first < window.start || range.last >= window.end)) return@mapNotNull null
    val prefix = source.substring(range.first, decoration.reveal.first)
    ComposerBlock(TextRange(range.first, range.last + 1), content, source.substring(range), prefix)
}

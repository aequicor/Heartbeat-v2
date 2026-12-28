package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock

/** Use parser ownership so literal list-looking text in code and diagrams stays literal. */
internal class ComposerListDocument(
    val source: String,
    overrides: Map<Int, ComposerListStyle> = mapOf(),
    forceLine: Int? = null,
) {
    var overflow: ComposerListItem? = null
    private val parents = mutableMapOf<Int, ComposerListItem>()
    private val fenceLines = mutableSetOf<Int>()
    private val rows = mutableMapOf<Int, ComposerListItem>()

    val items: List<ComposerListItem>

    init {
        collect(parseComposerMarkdown(source, forceLine).blocks)
        items = rows.values.distinct().sortedBy { it.line }
        for (item in items) item.level = parentOf(item)?.let { it.level + 1 } ?: 0
        items.groupBy { parentOf(it) }.values.forEach { it.resolveStyles(overrides) }
    }

    private fun collect(blocks: List<ReplyBlock>, parent: ComposerListItem? = null) {
        for (block in blocks) {
            when (block) {
                is ReplyBlock.ListBlock -> {
                    block.listRows(source).forEachIndexed { index, row ->
                        if (row != null) {
                            rows[row.line] = row
                            if (parent != null) parents[row.line] = parent
                            val children = block.items[index]
                            val first = children.firstOrNull()
                            if (first is ReplyBlock.Code || first is ReplyBlock.Diagram) {
                                fenceLines += source.lineAt(first.id)
                            }
                            children.continuationLines(source, row).forEach { rows[it] = row }
                        }
                        collect(block.items[index], row)
                    }
                }
                is ReplyBlock.Heading -> {
                    val row = block.pendingListItem(source)
                    if (row != null) {
                        rows[row.line] = row
                        val owner = ComposerListItem.at(source, source.lineAt(block.id))
                        if (owner != null) parents[row.line] = owner
                    }
                }
                is ReplyBlock.Quote -> collect(block.blocks, parent)
                else -> Unit
            }
        }
    }

    fun at(offset: Int): ComposerListItem? = rows[source.lineAt(offset)]

    fun parentOf(row: ComposerListItem) = parents[row.line]

    fun opensFence(line: Int) = line in fenceLines

    fun empty(row: ComposerListItem): Boolean {
        var line = row.line
        while (rows[line] === row) {
            val start = if (line == row.line) row.content else line + row.quote.length
            if (source.substring(start, source.listLineEnd(line)).isNotBlank()) return false
            line = source.afterLine(line)
        }
        return true
    }

    fun previousSibling(row: ComposerListItem): ComposerListItem? {
        var line = row.line
        while (line > 0) {
            line = source.lineAt(line - 1)
            val item = rows[line]
            if (item != null && item.depth <= row.depth) {
                return item.takeIf { it.quote == row.quote && it.depth == row.depth && parentOf(it) === parentOf(row) }
            }
            if (item == null && !isChildLine(line, row)) break
        }
        return null
    }

    private fun isChildLine(line: Int, row: ComposerListItem): Boolean {
        if (!source.startsWith(row.quote, line)) return false
        return source.listIndent(line, row.quote).columns() > row.depth ||
            source.substring(line, source.listLineEnd(line)).isBlank()
    }

    fun groupLines(row: ComposerListItem, selection: TextRange): List<Int> = buildList {
        var line = row.line
        while (line < source.length && source.startsWith(row.quote, line)) {
            if (line != row.line && line >= selection.max && !isChildLine(line, row)) break
            if (line in rows || source.substring(line, source.listLineEnd(line)).isNotBlank()) add(line)
            line = source.afterLine(line)
        }
    }

    fun renumber(row: ComposerListItem, delta: Int, buffer: TextFieldBuffer, limit: Int = Int.MAX_VALUE): Int {
        var previous = row.number ?: return 0
        val changed = mutableListOf<ComposerListItem>()
        var line = source.afterLine(row.line)
        while (line < source.length && changed.size < limit) {
            if (!isChildLine(line, row)) {
                val next = rows[line]?.takeIf { it.follows(row, previous) && parentOf(it) == parentOf(row) } ?: break
                previous++
                changed.add(next)
            }
            line = source.afterLine(line)
        }
        val last = changed.lastOrNull()
        if (last != null && last.style.format(previous + delta) == null) {
            overflow = last
            changed.clear()
        }
        val edits = ComposerListChanges(this)
        for (item in changed) {
            edits.rewrite(item, item.numbered(checkNotNull(item.number) + delta))
        }
        edits.applyTo(buffer)
        return changed.size
    }
}

internal fun String.lineAt(offset: Int) = lastIndexOf('\n', offset - 1) + 1

internal fun String.listLineEnd(line: Int): Int {
    val end = afterLine(line)
    return end - lineBreakLengthBefore(end)
}

internal fun String.listLineBreak(line: Int): String {
    val next = indexOf('\n', line)
    val end = if (next < 0) lastIndexOf('\n', line) else next
    return if (getOrNull(end - 1) == '\r') "\r\n" else "\n"
}

private fun ComposerListItem.follows(first: ComposerListItem, previous: Int): Boolean {
    val sameLevel = quote == first.quote && depth == first.depth && style == first.style && path == first.path
    return sameLevel && marker.last() == first.marker.last() && number == previous + 1
}

internal fun CharSequence.listIndent(line: Int, quote: String): String {
    val start = line + quote.length
    var end = start
    while (getOrNull(end) == ' ' || getOrNull(end) == '\t') end++
    return substring(start, end)
}

private fun List<ComposerListItem>.resolveStyles(overrides: Map<Int, ComposerListStyle>) {
    forEachIndexed { index, item ->
        val prior = getOrNull(index - 1)
        val next = getOrNull(index + 1)
        val uppercase = item.token.firstOrNull()?.isUpperCase() == true
        val latin = if (uppercase) ComposerListStyle.LatinUpper else ComposerListStyle.Latin
        val follows = prior != null && prior.isAlphabeticNeighbour(item, latin)
        val precedes = next != null && item.isAlphabeticNeighbour(next, latin)
        val ambiguous = item.style.isRoman
        val explicit = overrides[item.line]
        if (ambiguous && explicit != null && explicit.parse(item.token) != null) item.style = explicit
        else if (ambiguous && (follows || precedes)) item.style = latin
    }
}

private fun ComposerListItem.isAlphabeticNeighbour(next: ComposerListItem, latin: ComposerListStyle): Boolean {
    if (marker.last() != next.marker.last() || token.length != 1 || next.token.length != 1) return false
    val sameCase = token.first().isUpperCase() == next.token.first().isUpperCase()
    return sameCase && latin.parse(token)?.plus(1) == latin.parse(next.token)
}

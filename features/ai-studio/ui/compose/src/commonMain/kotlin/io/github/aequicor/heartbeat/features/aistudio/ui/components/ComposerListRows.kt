package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock

/** An empty item has no content node. Locate its raw marker at the same level,
 * skipping child items and continuation lines belonging to its previous sibling. */
internal fun ReplyBlock.ListBlock.listRows(source: String): List<ComposerListItem?> {
    val first = source.lineAt(id)
    val level = ComposerListItem.at(source, first)
    var next = first
    return itemMarkers.map { item ->
        val marker = item?.markerRange
        // The first child of a textless parent may be on the next line. The
        // parser then points at its indentation, before the child's own marker.
        val parsed = marker?.let { range ->
            ComposerListItem.at(source, range.first)?.takeIf { it.start in range }
        }
        val row = parsed ?: source.emptyListRow(next, level)
        if (row != null) next = source.afterLine(row.line)
        row
    }
}

private fun String.emptyListRow(from: Int, level: ComposerListItem?): ComposerListItem? {
    var line = from
    while (line < length && level != null) {
        val row = ComposerListItem.at(this, line)
        if (row != null && row.depth <= level.depth) {
            return row.takeIf {
                it.depth == level.depth && it.quote == level.quote && it.marker.last() == level.marker.last()
            }
        }
        line = afterLine(line)
    }
    return null
}

/** An indented empty bullet after an item looks like a Setext underline until its first letter. */
internal fun ReplyBlock.Heading.pendingListItem(source: String): ComposerListItem? {
    val parent = ComposerListItem.at(source, source.lineAt(id)) ?: return null
    val next = source.afterLine(id)
    return ComposerListItem.at(source, next)?.takeIf {
        it.marker == "-" && it.depth > parent.depth && it.content - 1 == markerRange?.last
    }
}

/** The parser omits blank lines, including a new Option+Enter before the first keystroke. */
internal fun List<ReplyBlock>.continuationLines(source: String, row: ComposerListItem): List<Int> {
    val parsed = mutableSetOf<Int>()
    for (paragraph in filterIsInstance<ReplyBlock.Paragraph>()) {
        for (spans in paragraph.lines) {
            val span = spans.firstOrNull() ?: continue
            val range = span.originalRange ?: span.constructRange
            if (range != null) parsed += source.lineAt(range.first)
        }
    }
    // Do not extend the parent paragraph across a child list or code block.
    val indent = row.continuation()
    return buildList {
        var next = source.afterLine(row.line)
        while (next < source.length) {
            val blank = source.startsWith(indent, next) && next + indent.length == source.listLineEnd(next)
            if (!blank && (next !in parsed || source.isFlushListTail(next))) break
            add(next)
            next = source.afterLine(next)
        }
    }
}

internal fun List<MarkdownDecoration>.listBreakContaining(offset: Int): IntRange? =
    firstOrNull { it.listBreak && offset > it.construct.first && offset <= it.construct.last }?.construct

internal fun List<MarkdownDecoration>.listContentStart(line: Int): Int =
    listBreakContaining(line)?.let { it.last + 1 } ?: line

// GFM admits unindented lines in a list paragraph. In user messages a return
// to the left margin ends the last item, even when its blank separator is deleted.
private fun String.isFlushListTail(line: Int): Boolean =
    getOrNull(line)?.let { !it.isWhitespace() && it != '>' } == true

internal fun List<ReplyBlock>.userListParagraphs(source: String): List<ReplyBlock> = buildList {
    for (block in this@userListParagraphs) {
        val list = block as? ReplyBlock.ListBlock
        val item = list?.items?.lastOrNull()
        val paragraph = item?.lastOrNull() as? ReplyBlock.Paragraph
        if (list == null || paragraph == null) {
            add(block)
            continue
        }
        val tail = paragraph.lines.indices.drop(1).firstOrNull { index ->
            val span = paragraph.lines[index].firstOrNull()
            val offset = (span?.originalRange ?: span?.constructRange)?.first
            offset != null && source.isFlushListTail(source.lineAt(offset))
        }
        if (tail == null) {
            add(block)
        } else {
            val first = paragraph.lines[tail].first()
            val start = source.lineAt(checkNotNull(first.originalRange ?: first.constructRange).first)
            val kept = item.dropLast(1) + paragraph.copy(lines = paragraph.lines.take(tail))
            add(list.copy(items = list.items.dropLast(1) + listOf(kept)))
            add(ReplyBlock.Paragraph(start, paragraph.lines.drop(tail)))
        }
    }
}

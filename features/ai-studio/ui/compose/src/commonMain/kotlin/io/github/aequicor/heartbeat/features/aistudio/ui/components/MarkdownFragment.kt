package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline

/**
 * Markdown fragment for a copied source [selection].
 *
 * The source is already Markdown, so the fragment is the source substring over expanded bounds:
 * inline constructs retain their delimiters around the selected characters. Block markers (heading
 * `#`, list `-`, code fences) expand only when the selection covers the block content. Copying a
 * single word inside a list item therefore yields `**word**`, not `- **word**`.
 */
internal fun markdownFragment(source: String, selection: IntRange): String {
    val start0 = selection.first.coerceIn(0, source.length)
    val end0 = (selection.last + 1).coerceIn(start0, source.length)
    if (start0 >= end0) return ""
    val constructs = mutableListOf<ReplyInline>()
    val markers = mutableListOf<MarkerSpan>()
    val blocks = parseComposerMarkdown(source).blocks
    val block = blocks.codeContaining(start0, end0)
    if (block != null) {
        val content = checkNotNull(block.contentRange)
        val start = block.openingFence?.first
        val end = block.closingFence?.last
        val complete = start0 == content.first && end0 >= source.bodyEnd(content)
        if (start != null && end != null && complete) {
            return source.substring(start, end + 1)
        }
        val selected = source.substring(start0, end0).replace("\r\n", "\n").removeSuffix("\n")
        if (selected.isNotBlank()) {
            return if ('\n' in selected) selected.asFencedMarkdownCode(block.language)
            else selected.asInlineMarkdownCode()
        }
    }
    collectSpans(blocks, constructs, markers)
    var start = start0
    var end = end0
    for (marker in markers) {
        if (start0 <= marker.content.first && end0 >= source.bodyEnd(marker.content)) {
            start = minOf(start, marker.full.first)
            end = maxOf(end, marker.full.last + 1)
        }
    }
    val fragment = source.wrapSelectedInlines(constructs, start, end)
    return source.closePartialFences(markers, start, end, fragment)
}

// A selection may start in one block and end in another. Restore the missing
// fence on either side, without expanding the selection to unselected code.
private fun String.closePartialFences(markers: List<MarkerSpan>, start: Int, end: Int, fragment: String): String {
    val first = markers.firstOrNull { it.fenced && start in it.content }
    val last = markers.firstOrNull { it.fenced && end - 1 in it.content }
    val prefix = if (first == null) "" else substring(first.full.first, first.content.first)
    val suffix = if (last == null) "" else substring(bodyEnd(last.content), last.full.last + 1)
    return prefix + fragment + suffix
}

private fun String.bodyEnd(content: IntRange): Int {
    val end = content.last + 1
    return end - lineBreakLengthBefore(end)
}

// Restore only the delimiter runs crossing each boundary. In particular, a
// partial label keeps its destination but cannot pull in unselected letters.
private fun String.wrapSelectedInlines(inlines: List<ReplyInline>, start: Int, end: Int): String {
    val groups = inlines.groupBy { it.constructRange }
    val before = mutableListOf<IntRange>()
    val after = mutableListOf<IntRange>()
    for ((range, spans) in groups) {
        if (range == null || (start !in range && end - 1 !in range)) continue
        val markers = spans.inlineDecorations(this, range, FontFamily.Monospace, MessageRichInk)
        for (marker in markers) {
            if (marker.opensBefore(start)) before += marker.construct
            if (marker.closesAfter(end)) after += marker.construct
        }
    }
    return buildString {
        for (range in before.sortedBy { it.first }) append(this@wrapSelectedInlines.substring(range))
        append(this@wrapSelectedInlines, start, end)
        for (range in after.sortedBy { it.first }) append(this@wrapSelectedInlines.substring(range))
    }
}

private fun MarkdownDecoration.opensBefore(start: Int): Boolean =
    isSyntax() && construct.first == reveal.first && start in (construct.last + 1) until reveal.last

private fun MarkdownDecoration.closesAfter(end: Int): Boolean =
    isSyntax() && construct.last + 1 == reveal.last && end in (reveal.first + 1)..construct.first

private fun MarkdownDecoration.isSyntax() = !construct.isEmpty() && text.isEmpty()

private data class MarkerSpan(val content: IntRange, val full: IntRange, val fenced: Boolean = false)

internal fun List<ReplyBlock>.codeContaining(start: Int, end: Int): ReplyBlock.Code? = firstNotNullOfOrNull { block ->
    when (block) {
        is ReplyBlock.Code -> block.takeIf { code ->
            code.contentRange?.let { start >= it.first && end <= it.last + 1 } == true
        }
        is ReplyBlock.Quote -> block.blocks.codeContaining(start, end)
        is ReplyBlock.ListBlock -> block.items.firstNotNullOfOrNull { it.codeContaining(start, end) }
        else -> null
    }
}

@Suppress("CyclomaticComplexMethod")
private fun collectSpans(
    blocks: List<ReplyBlock>,
    constructs: MutableList<ReplyInline>,
    markers: MutableList<MarkerSpan>,
) {
    for (block in blocks) {
        when (block) {
            is ReplyBlock.Paragraph -> block.lines.flatten().collectConstructs(constructs)
            is ReplyBlock.Heading -> {
                block.text.collectConstructs(constructs)
                val first = block.text.firstOrNull()?.originalRange?.first
                val last = block.text.lastOrNull()?.originalRange?.last
                val marker = block.markerRange
                if (first != null && last != null && marker != null) {
                    markers.add(MarkerSpan(first..last, minOf(first, marker.first)..maxOf(last, marker.last)))
                }
            }
            is ReplyBlock.Quote -> {
                val content = contentSpan(block)
                if (content != null) markers.add(MarkerSpan(content, block.id..content.last))
                collectSpans(block.blocks, constructs, markers)
            }
            is ReplyBlock.ListBlock -> {
                block.items.forEachIndexed { index, item ->
                    val marker = block.itemMarkers.getOrNull(index)
                    val content = item.firstOrNull()?.let(::contentSpan)
                    if (marker != null && content != null) {
                        markers.add(MarkerSpan(content, marker.markerRange.first..content.last))
                    }
                    collectSpans(item, constructs, markers)
                }
            }
            is ReplyBlock.Code -> {
                val content = block.contentRange
                val opening = block.openingFence
                if (content != null && opening != null && !content.isEmpty()) {
                    val fullEnd = block.closingFence?.last ?: content.last
                    markers.add(MarkerSpan(content, opening.first..fullEnd, fenced = block.closingFence != null))
                }
            }
            is ReplyBlock.Table -> {
                val range = block.sourceRange
                if (range != null && !range.isEmpty()) markers.add(MarkerSpan(range, range))
            }
            is ReplyBlock.Diagram, is ReplyBlock.Rule -> Unit
        }
    }
}

private fun List<ReplyInline>.collectConstructs(constructs: MutableList<ReplyInline>) {
    for (inline in this) {
        val construct = inline.constructRange
        if (construct != null) constructs.add(inline)
    }
}

@Suppress("CyclomaticComplexMethod")
private fun contentSpan(block: ReplyBlock): IntRange? = when (block) {
    is ReplyBlock.Paragraph -> {
        val inlines = block.lines.flatten()
        val first = inlines.firstOrNull()?.originalRange?.first
        val last = inlines.lastOrNull()?.originalRange?.last
        if (first != null && last != null) first..last else null
    }
    is ReplyBlock.Heading -> {
        val first = block.text.firstOrNull()?.originalRange?.first
        val last = block.text.lastOrNull()?.originalRange?.last
        if (first != null && last != null) first..last else null
    }
    is ReplyBlock.Code -> block.contentRange
    is ReplyBlock.Table -> block.sourceRange
    is ReplyBlock.Quote -> {
        val first = block.blocks.firstOrNull()?.let(::contentSpan)?.first
        val last = block.blocks.lastOrNull()?.let(::contentSpan)?.last
        if (first != null && last != null) first..last else null
    }
    is ReplyBlock.ListBlock -> {
        val first = block.items.firstOrNull()?.firstOrNull()?.let(::contentSpan)?.first
        val last = block.items.lastOrNull()?.lastOrNull()?.let(::contentSpan)?.last
        if (first != null && last != null) first..last else null
    }
    is ReplyBlock.Diagram, is ReplyBlock.Rule -> null
}

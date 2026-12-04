package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown

/**
 * Markdown fragment for a copied source [selection].
 *
 * The source is already Markdown, so the fragment is the source substring over expanded bounds:
 * inline constructs (emphasis, code, links) expand on intersection, while block markers (heading
 * `#`, list `-`, code fences) expand only when the selection covers the block content. Copying a
 * single word inside a list item therefore yields `**word**`, not `- **word**`.
 */
internal fun markdownFragment(source: String, selection: IntRange): String {
    val start0 = selection.first.coerceIn(0, source.length)
    val end0 = (selection.last + 1).coerceIn(start0, source.length)
    if (start0 >= end0) return ""
    val constructs = mutableListOf<IntRange>()
    val markers = mutableListOf<MarkerSpan>()
    val blocks = parseReplyMarkdown(source).blocks
    blocks.codeContaining(start0, end0)?.let { block ->
        val selected = source.substring(start0, end0).replace("\r\n", "\n").removeSuffix("\n")
        if (selected.isNotBlank()) {
            return if ('\n' in selected) selected.asFencedMarkdownCode(block.language)
            else selected.asInlineMarkdownCode()
        }
    }
    collectSpans(blocks, constructs, markers)
    var start = start0
    var end = end0
    for (construct in constructs) {
        if (construct.first < end0 && start0 <= construct.last) {
            start = minOf(start, construct.first)
            end = maxOf(end, construct.last + 1)
        }
    }
    for (marker in markers) {
        if (start0 <= marker.content.first && end0 >= marker.content.last + 1) {
            start = minOf(start, marker.full.first)
            end = maxOf(end, marker.full.last + 1)
        }
    }
    return source.substring(start.coerceIn(0, source.length), end.coerceIn(0, source.length))
}

private data class MarkerSpan(val content: IntRange, val full: IntRange)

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
    constructs: MutableList<IntRange>,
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
            is ReplyBlock.Quote -> collectSpans(block.blocks, constructs, markers)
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
                    markers.add(MarkerSpan(content, opening.first..fullEnd))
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

private fun List<ReplyInline>.collectConstructs(constructs: MutableList<IntRange>) {
    for (inline in this) {
        val construct = inline.constructRange
        if (construct != null) constructs.add(construct)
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

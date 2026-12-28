package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeLine
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument

internal fun String.fenceLabelStart(opening: IntRange): Int? {
    val markerStart = fenceMarkerStart(opening) ?: return null
    val marker = this[markerStart]
    var label = markerStart + 1
    while (label <= opening.last && this[label] == marker) label++
    while (label <= opening.last && this[label].isWhitespace()) label++
    return label.takeIf { it <= opening.last }
}

internal fun ReplyBlock.Code.openingLineCodeRange(source: String): IntRange? {
    val opening = openingFence ?: return null
    if (closingFence == null || contentRange?.isEmpty() != true) return null
    val start = source.fenceLabelStart(opening) ?: return null
    val info = start..opening.last
    val label = source.substring(info).trimEnd()
    // An identifier can still be a normal language tag for an empty fence.
    return info.takeUnless { label.all { it.isLetterOrDigit() || it in "_+.#-" } }
}

internal fun ReplyBlock.Code.openingFenceInfo(source: String): String? {
    val opening = openingFence ?: return null
    if (contentRange?.first?.let { it in opening } == true) return null
    val start = source.fenceLabelStart(opening) ?: return null
    return source.substring(start..opening.last).trimEnd()
}

internal fun ReplyBlock.Code.withOpeningLineCode(source: String): ReplyBlock.Code {
    val range = openingLineCodeRange(source) ?: return this
    val code = source.substring(range)
    return copy(language = null, source = code, lines = listOf(ReplyCodeLine(code, emptyList())), contentRange = range)
}

internal fun ReplyDocument.openingLineCodeForHtml(source: String): String {
    val htmlSource = StringBuilder()
    var copiedUntil = 0
    blocks.forEachCode { block ->
        val range = block.openingLineCodeRange(source) ?: return@forEachCode
        // The closing line carries the indentation and quote markers required by the container.
        val closing = checkNotNull(block.closingFence)
        val prefixEnd = source.fenceMarkerStart(closing) ?: closing.first
        htmlSource.append(source, copiedUntil, range.first).append('\n').append(source, closing.first, prefixEnd)
        copiedUntil = range.first
    }
    if (copiedUntil == 0) return source
    return htmlSource.append(source, copiedUntil, source.length).toString()
}

internal fun String.fenceMarkerStart(range: IntRange): Int? = range.firstOrNull { this[it] == '`' || this[it] == '~' }

private fun List<ReplyBlock>.forEachCode(visit: (ReplyBlock.Code) -> Unit) {
    for (block in this) {
        when (block) {
            is ReplyBlock.Code -> visit(block)
            is ReplyBlock.Quote -> block.blocks.forEachCode(visit)
            is ReplyBlock.ListBlock -> block.items.forEach { it.forEachCode(visit) }
            else -> Unit
        }
    }
}

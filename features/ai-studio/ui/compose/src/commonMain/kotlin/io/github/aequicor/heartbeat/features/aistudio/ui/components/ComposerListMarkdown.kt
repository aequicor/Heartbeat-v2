package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown

// Feed the GFM parser same-width numeric markers. All ranges continue to refer
// to the real draft. Text, labels, clipboard and transport always use the original.
internal fun parseComposerMarkdown(source: String, forceLine: Int? = null): ReplyDocument =
    parseReplyMarkdown(source.withNumericMarkers(forceLine) ?: source)

private val ExtendedMarker = Regex(
    """(?m)^(?:[ \t]{0,3}>[ \t]?)*[ \t]*(?:[a-zA-Zа-яА-ЯёЁ]+|\d+(?:\.\d+)+)[.)](?=[ \t]|\r?$)""",
)
private val Fence = Regex("""(?:[ \t]*>[ \t]?)*[ \t]*(?:(?:[-*+]|\d+[.)])[ \t]+)?(`{3,}|~{3,})""")

internal fun String.withNumericMarkers(forceLine: Int? = null): String? {
    if (!ExtendedMarker.containsMatchIn(this)) return null
    var fence: String? = null
    val result = StringBuilder(this)
    var line = 0
    while (line < length) {
        val boundary = Fence.matchAt(this, line)
        val ticks = boundary?.groupValues?.get(1)
        val open = fence
        if (open != null) {
            if (ticks != null && ticks.startsWith(open) &&
                substring(boundary.range.last + 1, afterLine(line)).isBlank()
            ) fence = null
        } else {
            val row = ComposerListItem.at(this, line)
            row?.maskMarker(this, result, forceLine == line)
            fence = ticks ?: row?.let { Fence.matchAt(this, it.content)?.groupValues?.get(1) }
        }
        line = afterLine(line)
    }
    return result.toString().takeUnless { it == this }
}

private fun ComposerListItem.maskMarker(source: String, result: StringBuilder, force: Boolean) {
    if (!force && !isExtendedMarker(source)) return
    // GFM permits at most nine digits. Reserve the excess as indentation and
    // marker spacing, keeping every source position after a long Roman marker.
    val extra = (token.length - MaxMarkerDigits).coerceAtLeast(0)
    val leading = minOf(extra, MaxIndent)
    val last = start + token.length - extra + leading - 1
    for (index in start..start + token.length) {
        result[index] = when {
            index < start + leading || index > last + 1 -> ' '
            index == last + 1 -> marker.last()
            index == last -> '1'
            else -> '0'
        }
    }
}

private const val MaxMarkerDigits = 9
private const val MaxIndent = 3

private fun ComposerListItem.isExtendedMarker(source: String): Boolean {
    if (style == ComposerListStyle.Decimal || !style.ordered) return false
    val abbreviation = marker == "см." || marker == "ул."
    val initial = style == ComposerListStyle.Russian && marker.endsWith('.') &&
        (token.first().isUpperCase() || marker == "г.")
    val first = source.getOrNull(content)
    val ambiguous = first == null || first.isWhitespace() || first.isUpperCase()
    return !abbreviation && (!initial || !ambiguous)
}

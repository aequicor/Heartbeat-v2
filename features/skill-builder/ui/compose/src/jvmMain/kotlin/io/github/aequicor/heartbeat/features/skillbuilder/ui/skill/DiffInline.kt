package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

private val InlineToken = Regex("\\s+|[\\p{L}\\p{N}_]+|[^\\s\\p{L}\\p{N}_]")
private const val MaxInlineTokenProduct = 250_000L

private data class Token(val text: String, val range: IntRange)

internal fun inlineHighlights(lines: List<DiffFile.Line>): Map<Int, List<IntRange>> {
    val result = mutableMapOf<Int, List<IntRange>>()
    var index = 0
    while (index < lines.size) {
        if (lines[index].kind != '-') {
            index++
            continue
        }
        val removedStart = index
        while (index < lines.size && lines[index].kind == '-') index++
        val removedEnd = index
        val addedStart = index
        while (index < lines.size && lines[index].kind == '+') index++
        val addedEnd = index
        val pairs = minOf(removedEnd - removedStart, addedEnd - addedStart)
        for (pair in 0 until pairs) {
            val oldLine = lines[removedStart + pair]
            val newLine = lines[addedStart + pair]
            val (oldRanges, newRanges) = wordHighlights(oldLine.text, newLine.text)
            if (oldRanges.isNotEmpty()) result[oldLine.key] = oldRanges
            if (newRanges.isNotEmpty()) result[newLine.key] = newRanges
        }
    }
    return result
}

private data class WordHighlights(
    val before: List<IntRange> = listOf(),
    val after: List<IntRange> = listOf(),
)

private fun wordHighlights(before: String, after: String): WordHighlights {
    if (before == after) return WordHighlights()
    val left = tokens(before)
    val right = tokens(after)
    return when {
        left.isEmpty() || right.isEmpty() -> WordHighlights(before.fullRange(), after.fullRange())
        left.size.toLong() * right.size > MaxInlineTokenProduct -> WordHighlights()
        else -> unmatchedTokens(left, right)
    }
}

private fun String.fullRange(): List<IntRange> = if (isEmpty()) listOf() else listOf(0..lastIndex)

private fun unmatchedTokens(left: List<Token>, right: List<Token>): WordHighlights {
    val lcs = Array(left.size + 1) { IntArray(right.size + 1) }
    for (i in left.indices.reversed()) {
        for (j in right.indices.reversed()) {
            lcs[i][j] = if (left[i].text == right[j].text) {
                lcs[i + 1][j + 1] + 1
            } else {
                maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
    }
    val oldRanges = mutableListOf<IntRange>()
    val newRanges = mutableListOf<IntRange>()
    var i = 0
    var j = 0
    while (i < left.size && j < right.size) {
        when {
            left[i].text == right[j].text -> {
                i++
                j++
            }
            lcs[i + 1][j] >= lcs[i][j + 1] -> oldRanges.add(left[i++].range)
            else -> newRanges.add(right[j++].range)
        }
    }
    while (i < left.size) oldRanges.add(left[i++].range)
    while (j < right.size) newRanges.add(right[j++].range)
    return WordHighlights(merge(oldRanges), merge(newRanges))
}

private fun tokens(text: String): List<Token> =
    InlineToken.findAll(text).map { Token(it.value, it.range) }.toList()

private fun merge(ranges: List<IntRange>): List<IntRange> {
    val merged = mutableListOf<IntRange>()
    ranges.forEach { range ->
        val last = merged.lastOrNull()
        if (last != null && range.first <= last.last + 1) {
            merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
        } else {
            merged.add(range)
        }
    }
    return merged
}

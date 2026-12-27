package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

private const val MaxMatchesPerLine = 16

/** Match the terminator as part of its line. A final newline is not an extra blank row. */
internal fun String.diffLines(): List<String> = buildList {
    var from = 0
    while (from < length) {
        val end = indexOf('\n', from)
        if (end == -1) {
            add(substring(from))
            break
        }
        add(substring(from, end + 1))
        from = end + 1
    }
}

internal fun hypothesisDiff(before: String, after: String): List<Pair<Char, String>> {
    val old = before.diffLines()
    val new = after.diffLines()
    val common = minOf(old.size, new.size)
    var start = 0
    while (start < common && old[start] == new[start]) start++
    var tail = 0
    while (tail < common - start && old[old.lastIndex - tail] == new[new.lastIndex - tail]) tail++
    val matches = LineMatches(new, start, new.size - tail).find(old, old.size - tail)
    return buildList {
        var left = 0
        var right = start
        while (left < start) add(' ' to old[left++])
        for (match in matches) {
            while (left < match.left) add('-' to old[left++])
            while (right < match.right) add('+' to new[right++])
            add(' ' to old[left++])
            right++
        }
        while (left < old.size - tail) add('-' to old[left++])
        while (right < new.size - tail) add('+' to new[right++])
        while (left < old.size) add(' ' to old[left++])
    }
}

/**
 * Hunt–Szymanski with a bounded set of candidates for repeated lines. Traverse matching new
 * positions backwards so an old line can never be used twice. Equal lines are the only anchors.
 */
private class LineMatches(new: List<String>, private val start: Int, end: Int) {

    class Match(val left: Int, val right: Int, val previous: Match?)

    private val positions = (start until end).groupBy { new[it] }
    private val tails = mutableListOf<Match>()
    private val occurrences = mutableMapOf<String, Int>()

    fun find(old: List<String>, end: Int): List<Match> {
        for (left in start until end) {
            val text = old[left]
            val indices = positions[text] ?: continue
            val candidates = if (indices.size <= MaxMatchesPerLine) indices.indices else window(text, indices.size)
            for (index in candidates.reversed()) {
                extend(left, indices[index])
            }
        }
        return generateSequence(tails.lastOrNull()) { it.previous }.toList().asReversed()
    }

    // Avoid a quadratic number of pairs for repeated blank lines, braces and boilerplate.
    private fun window(text: String, size: Int): IntRange {
        val occurrence = occurrences.getOrElse(text) { 0 }
        occurrences[text] = occurrence + 1
        val first = (occurrence - MaxMatchesPerLine / 2).coerceIn(0, size - MaxMatchesPerLine)
        return first until first + MaxMatchesPerLine
    }

    private fun extend(left: Int, right: Int) {
        val index = tails.binarySearchBy(right) { it.right }
        if (index >= 0) return
        val length = index.inv()
        val next = Match(left, right, tails.getOrNull(length - 1))
        if (length == tails.size) tails.add(next) else tails[length] = next
    }
}

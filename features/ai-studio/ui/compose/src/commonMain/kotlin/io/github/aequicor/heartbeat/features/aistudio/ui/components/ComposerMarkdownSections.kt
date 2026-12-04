package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange

/** Blank-line boundaries where a long top-level Markdown document can be parsed in sections. */
internal class ComposerMarkdownSections private constructor(private val boundaries: List<Int>) {

    fun covering(window: TextRange): TextRange {
        val first = boundaries.binarySearch(window.start).let { if (it < 0) it.inv() - 1 else it }
        val last = boundaries.binarySearch(window.end).let { if (it < 0) it.inv() else it }
        return TextRange(boundaries[first], boundaries[last])
    }

    private data class Fence(val marker: Char, val length: Int)

    companion object {

        fun index(source: String): ComposerMarkdownSections? =
            if ('\r' in source) null else indexLfSections(source)

        private fun indexLfSections(source: String): ComposerMarkdownSections? {
            val boundaries = mutableListOf(0)
            var fence: Fence? = null
            var start = 0
            while (start < source.length) {
                val end = source.indexOf('\n', start).let { if (it < 0) source.length else it }
                val next = (end + 1).coerceAtMost(source.length)
                val open = fence
                if (open != null) {
                    if (source.closesFence(start, end, open)) fence = null
                } else if (start == end) {
                    boundaries.add(next)
                } else {
                    val opened = source.opensFence(start, end)
                    if (source.startsContainer(start, end) ||
                        opened == null && source.hasCrossSectionSyntax(start, end)
                    ) return null
                    fence = opened
                }
                start = next
            }
            if (boundaries.last() != source.length) boundaries += source.length
            return ComposerMarkdownSections(boundaries)
        }

        private fun String.startsContainer(start: Int, end: Int): Boolean {
            val first = this[start]
            if (first in " \t-+>" || first == '*' && getOrNull(start + 1)?.isWhitespace() == true) return true
            var position = start
            while (position < end && this[position] in '0'..'9') position++
            return position > start && position < end && (this[position] == '.' || this[position] == ')')
        }

        private fun String.hasCrossSectionSyntax(start: Int, end: Int): Boolean {
            for (index in start until end) {
                // HTML blocks can run across empty lines. Reference links can resolve in another section.
                if (this[index] == '<' || this[index] == '[') return true
            }
            return false
        }

        private fun String.opensFence(start: Int, end: Int): Fence? {
            val marker = this[start]
            if (marker != '`' && marker != '~') return null
            var position = start
            while (position < end && this[position] == marker) position++
            val length = position - start
            val containsBacktickInInfo = marker == '`' && indexOf('`', position) in position until end
            return Fence(marker, length).takeIf { length >= MinFenceLength && !containsBacktickInInfo }
        }

        private fun String.closesFence(start: Int, end: Int, fence: Fence): Boolean {
            var position = start
            while (position < end && this[position] == ' ' && position - start < MaxClosingFenceIndent) position++
            val markerStart = position
            while (position < end && this[position] == fence.marker) position++
            if (position - markerStart < fence.length) return false
            while (position < end && (this[position] == ' ' || this[position] == '\t')) position++
            return position == end
        }
    }
}

private const val MinFenceLength = 3
private const val MaxClosingFenceIndent = 3

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument

/**
 * A closed, top-level fence is independent of the surrounding Markdown. When an edit stays on
 * one line of its body, reparse that fence and keep the surrounding document's decorations.
 */
internal class ComposerMarkdownDecorations(
    private val decorate: (ReplyDocument, String) -> List<MarkdownDecoration>,
) {

    private var source = ""
    private var decorations = emptyList<MarkdownDecoration>()
    private var fences = emptyList<Fence>()
    private var checkedSource: String? = null
    private var sections: ComposerMarkdownSections? = null

    fun forWindow(text: String, window: TextRange, pendingSpace: Int?): List<MarkdownDecoration> {
        if (pendingSpace != null && pendingSpace in window) {
            // Keep source offsets stable while "1." can still become either a
            // decimal or a list. The provisional space must not move the caret
            // or cause the parser to indent this paragraph and its neighbours.
            val placeholder = "\u200B"
            val plain = text.replaceRange(pendingSpace, pendingSpace + 1, placeholder)
            val space = MarkdownDecoration(pendingSpace..pendingSpace, placeholder, reveal = IntRange.EMPTY)
            return (forWindow(plain, window) + space).sortedBy { it.construct.first }
        }
        return forWindow(text, window)
    }

    fun forWindow(text: String, window: TextRange): List<MarkdownDecoration> {
        if (window.length == text.length || text.length < LargeDraftCharacters) return forSource(text)
        if (checkedSource != text) {
            sections = ComposerMarkdownSections.index(text)
            checkedSource = text
        }
        val section = sections?.covering(window)?.takeIf { it.length <= MaxIndependentFragmentCharacters }
        return if (section == null) {
            forSource(text)
        } else {
            val fragment = text.substring(section.start, section.end)
            decorate(parseComposerMarkdown(fragment), fragment).map { it.shifted(section.start) }
        }
    }

    fun forSource(text: String): List<MarkdownDecoration> {
        if (source == text) return decorations
        if (!updateFence(text)) {
            val document = parseComposerMarkdown(text)
            decorations = decorate(document, text)
            fences = document.blocks.mapNotNull { it.fence() }
        }
        source = text
        return decorations
    }

    private fun updateFence(text: String): Boolean {
        if (fences.isEmpty()) return false
        val start = source.commonPrefixWith(text).length
        val limit = minOf(source.length, text.length) - start
        var suffix = 0
        while (suffix < limit && source[source.lastIndex - suffix] == text[text.lastIndex - suffix]) suffix++
        val end = source.length - suffix
        val newEnd = text.length - suffix
        val fenceIndex = fences.indexOfFirst { start in it.body && end <= it.body.last + 1 }
        if (fenceIndex < 0 || source.hasLineBreak(start, end) || text.hasLineBreak(start, newEnd)) return false

        val fence = fences[fenceIndex]
        val offset = text.length - source.length
        val nextClose = fence.end + offset
        val nextLine = when {
            text.startsWith("\r\n", nextClose) -> nextClose + 2
            text.getOrNull(nextClose) == '\n' -> nextClose + 1
            else -> nextClose
        }
        val fragment = text.substring(fence.start, nextLine)
        val document = parseComposerMarkdown(fragment)
        val parsed = document.blocks.singleOrNull()?.fence()
        if (parsed == null || parsed.end + fence.start != nextClose) return false

        val replacement = decorate(document, fragment).map { it.shifted(fence.start) }
        val first = decorations.indexOfFirst { it.construct.first >= fence.start }.takeIf { it >= 0 } ?: return false
        val last = decorations.indexOfFirst { it.construct.first >= fence.end }.takeIf { it >= 0 } ?: decorations.size

        decorations = buildList(decorations.size - (last - first) + replacement.size) {
            addAll(decorations.subList(0, first))
            addAll(replacement)
            for (index in last until decorations.size) add(decorations[index].shifted(offset))
        }
        fences = fences.mapIndexed { index, existing ->
            when {
                index < fenceIndex -> existing
                index == fenceIndex -> parsed.shifted(fence.start)
                else -> existing.shifted(offset)
            }
        }
        return true
    }

    private fun ReplyBlock.fence(): Fence? {
        val code = this as? ReplyBlock.Code ?: return null
        val opening = code.openingFence ?: return null
        val closing = code.closingFence ?: return null
        val content = code.contentRange?.takeUnless(IntRange::isEmpty) ?: return null
        return Fence(opening.first, closing.last + 1, content)
    }

    private data class Fence(val start: Int, val end: Int, val body: IntRange) {
        fun shifted(offset: Int) = Fence(start + offset, end + offset, body.shifted(offset))
    }
}

private const val LargeDraftCharacters = 32_768
private const val MaxIndependentFragmentCharacters = 16_384

private fun String.hasLineBreak(start: Int, end: Int): Boolean =
    (start until end).any { this[it] == '\n' || this[it] == '\r' }

private fun IntRange.shifted(offset: Int): IntRange = first + offset..last + offset

private fun MarkdownDecoration.shifted(offset: Int): MarkdownDecoration = if (offset == 0) this else copy(
    construct = construct.shifted(offset),
    styleRange = styleRange?.shifted(offset),
    reveal = reveal.shifted(offset),
    codeSurface = codeSurface?.shifted(offset),
)

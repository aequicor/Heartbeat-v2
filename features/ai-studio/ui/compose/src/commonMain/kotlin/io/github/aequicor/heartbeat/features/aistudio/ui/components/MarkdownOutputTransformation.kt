@file:Suppress("TooManyFunctions")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.LocalPromptLink
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors

internal fun ReplyDocument.markdownDecorations(
    source: String,
    headingStyle: (Int) -> SpanStyle = { SpanStyle(fontWeight = FontWeight.SemiBold) },
    codeStyle: TextStyle = TextStyle.Default.copy(fontFamily = FontFamily.Monospace),
    chipStyle: SpanStyle = SpanStyle(fontWeight = FontWeight.Medium, color = AuroraColors.DesktopPrimaryAction),
    ink: AuroraRichInk = MessageRichInk,
    geometry: ComposerMarkdownGeometry? = null,
): List<MarkdownDecoration> {
    val grouped = linkedMapOf<IntRange, MutableList<ReplyInline>>()
    collectInlines(blocks).forEach { inline ->
        val original = inline.originalRange
        val construct = inline.constructRange ?: original?.takeIf {
            it.last + 1 - it.first != inline.text.length
        } ?: return@forEach
        // GFM may parse a footnote reference as a relative attachment link.
        if (source.startsWith("[^", construct.first)) return@forEach
        grouped.getOrPut(construct) { mutableListOf() } += inline
    }
    val monospace = codeStyle.fontFamily ?: FontFamily.Monospace
    val inlineDecorations = grouped.flatMap { (construct, inlines) ->
        val reference = inlines.singleOrNull()?.takeIf { it.attachmentReference || it.promptSnippet }
        if (reference != null) {
            listOf(MarkdownDecoration(construct, "$LinkChipLead${reference.text}\u00A0", chipStyle, link = true))
        } else {
            inlines.inlineDecorations(source, construct, monospace, ink)
        }
    }
    val blockDecorations = mutableListOf<MarkdownDecoration>()
    collectBlockDecorations(blocks, source, headingStyle, geometry, blockDecorations) { block ->
        // An unfinished nested fence has no reliable end outside its list or quote.
        if (block.closingFence != null || blocks.any { it === block }) {
            codeDecorations(block, source, codeStyle, geometry, blockDecorations, ink.syntax)
        }
    }
    geometry?.addTextParagraphs(source, blocks, blockDecorations)
    if (geometry != null) addComposerBlocks(blocks, source, blockDecorations)
    // At a shared start, a replacement owns all source stops inside the consumed range.
    // Keep it after zero-length styles so the offset lookup never subtracts its shift twice.
    return (inlineDecorations + blockDecorations).sortedWith(compareBy(
        { it.construct.first },
        { !it.construct.isEmpty() },
    ))
}

/** Prompt-link chips available without a parsed preview, so they survive typing and bootstrap. */
internal fun promptLinkDecorations(source: String): List<MarkdownDecoration> =
    LocalPromptLink.findInComposer(source).map { it.promptLinkDecoration() }.toList()

private fun LocalPromptLink.promptLinkDecoration(
    style: SpanStyle = SpanStyle(fontWeight = FontWeight.Medium, color = AuroraColors.DesktopPrimaryAction),
) = MarkdownDecoration(
    construct = range,
    text = "$LinkChipLead$label\u00A0",
    style = style,
    link = true,
)

private fun collectInlines(blocks: List<ReplyBlock>): List<ReplyInline> = blocks.flatMap { block ->
    when (block) {
        is ReplyBlock.Paragraph -> block.lines.flatten()
        is ReplyBlock.Heading -> block.text
        is ReplyBlock.Quote -> collectInlines(block.blocks)
        is ReplyBlock.ListBlock -> collectInlines(block.items.flatten())
        is ReplyBlock.Table -> block.header.flatten() + block.rows.flatten().flatten()
        is ReplyBlock.Code, is ReplyBlock.Diagram, is ReplyBlock.Rule -> listOf()
    }
}

private fun collectBlockDecorations(
    blocks: List<ReplyBlock>,
    source: String,
    headingStyle: (Int) -> SpanStyle,
    geometry: ComposerMarkdownGeometry?,
    out: MutableList<MarkdownDecoration>,
    level: Int = 0,
    code: (ReplyBlock.Code) -> Unit,
) {
    blocks.forEach { block ->
        when (block) {
            is ReplyBlock.Heading -> headingDecoration(block, source, headingStyle)?.let { heading ->
                out += heading
                // The heading keeps the same font metrics when its source markers are visible.
                val textRange = checkNotNull(heading.styleRange)
                val start = minOf(textRange.first, heading.construct.first)
                out += heading.copy(
                    construct = start until start,
                    text = "",
                    styleRange = start..textRange.last,
                    rawOnly = true,
                )
            }
            is ReplyBlock.ListBlock -> {
                block.listDecorations(source, geometry, out, level)
                block.items.forEach {
                    collectBlockDecorations(it, source, headingStyle, geometry, out, level + 1, code)
                }
            }
            is ReplyBlock.Quote -> {
                block.quoteDecorations(source, geometry, out)
                collectBlockDecorations(block.blocks, source, headingStyle, geometry, out, level, code)
            }
            is ReplyBlock.Code -> code(block)
            is ReplyBlock.Table -> tableDecoration(block, FontFamily.Monospace)?.let(out::add)
            is ReplyBlock.Rule -> out += block.ruleDecoration(source)
            is ReplyBlock.Paragraph, is ReplyBlock.Diagram -> Unit
        }
    }
}

private val ReplyInline.sourceRange: IntRange? get() = constructRange ?: originalRange

@Suppress("ReturnCount")
private fun headingDecoration(
    block: ReplyBlock.Heading,
    source: String,
    headingStyle: (Int) -> SpanStyle,
): MarkdownDecoration? {
    val marker = block.markerRange
        ?.takeIf { !it.isEmpty() && it.first in source.indices && it.last < source.length } ?: return null
    val reveal = block.revealRange ?: return null
    val first = block.text.firstOrNull()?.sourceRange?.first ?: return null
    val last = block.text.last().sourceRange?.last ?: return null
    if (first > last || last !in source.indices || block.pendingListItem(source) != null) return null
    val atx = marker.first == reveal.first
    val activeLineEnd = source.indexOf('\n', last + 1).let { if (it < 0) source.length else it }
    return MarkdownDecoration(
        construct = if (atx) marker.first until first else marker,
        text = "",
        style = headingStyle(block.level),
        styleRange = first..last,
        reveal = reveal.first..(if (atx) activeLineEnd else reveal.last + 1),
    )
}

private fun tableDecoration(block: ReplyBlock.Table, codeFont: FontFamily): MarkdownDecoration? {
    val range = block.sourceRange?.takeIf { !it.isEmpty() } ?: return null
    return MarkdownDecoration(
        construct = range.first until range.first,
        text = "",
        style = SpanStyle(fontFamily = codeFont),
        styleRange = range,
        reveal = range,
    )
}

/**
 * Applies [decorations] to the field output, hiding every construct the caret has left.
 *
 * The visible set, offset table and displayed text are rebuilt when the selection changes.
 */
internal class MarkdownOutputTransformation(
    private val decorations: List<MarkdownDecoration>,
    private val source: String,
    private val composition: TextRange? = null,
    private val editing: Boolean = true,
    private val pressedSelection: () -> TextRange? = { null },
) : OutputTransformation {

    // A triple delimiter also serves as a pending fence. Retain its editable
    // outer stops so backspace can remove just one tick while composing it.
    private val inlineCodeEdges = decorations.filter {
        it.inlineCode && !source.startsWith("```", it.reveal.first)
    }.map { it.reveal }.toSet()
    private var preparedSelection: TextRange? = null
    private var visible: List<MarkdownDecoration> = listOf()
    private var constructStarts = IntArray(0)
    private var shifts = IntArray(1)
    private var display: String? = null
    private var breaks = listOf<TextRange>()

    override fun TextFieldBuffer.transformOutput() {
        if (!asCharSequence().contentEquals(source)) return
        applyMarkdown(selection)
    }

    fun TextFieldBuffer.applyMarkdown(sourceSelection: TextRange) {
        prepare(sourceSelection)
        for (decoration in visible.asReversed()) {
            if (decoration.construct.isEmpty() && decoration.text.isEmpty()) continue
            replace(decoration.construct.first, decoration.construct.last + 1, decoration.text)
        }
        // A ParagraphStyle boundary already starts a new visual line. Keep the newline's
        // cursor stop as trailing whitespace so arrows and drags still reach both edges.
        for (range in breaks) replace(range.start, range.end, " ".repeat(range.length))
        for (decoration in visible) {
            val range = decoration.styleRange
            val start = displayOffset(range?.first ?: decoration.construct.first)
            val end = if (range == null) start + decoration.text.length else displayOffset(range.last + 1)
            if (start < end) {
                decoration.style?.let { addStyle(it, start, end) }
                decoration.paragraph?.let { addStyle(it, start, end) }
            }
            for (highlight in decoration.highlights) {
                addStyle(highlight.item, start + highlight.start, start + highlight.end)
            }
        }
    }

    /** The text this transformation produces for [selection], used to reject a stale layout. */
    fun displayText(selection: TextRange): String {
        prepare(selection)
        return display ?: buildDisplayText().also { display = it }
    }

    /** Display ranges of prompt-link chips, used by the field decoration. */
    fun displayLinks(selection: TextRange): List<TextRange> {
        prepare(selection)
        return visible.filter { it.link && it.text.isNotEmpty() }.mapNotNull { decoration ->
            val start = displayOffset(decoration.construct.first)
            val end = (start + decoration.text.length).coerceAtMost(source.length - shifts.last())
            if (start < end) TextRange(start, end) else null
        }
    }

    fun displayInlineCode(selection: TextRange): List<TextRange> {
        prepare(selection)
        return visible.mapNotNull { decoration ->
            if (!decoration.inlineCode) return@mapNotNull null
            val range = decoration.styleRange ?: return@mapNotNull null
            val start = displayOffset(range.first)
            val end = displayOffset(range.last + 1)
            if (start < end) TextRange(start, end) else null
        }
    }

    fun displayDividers(selection: TextRange): List<Pair<Int, ComposerDivider>> {
        prepare(selection)
        return visible.mapNotNull { decoration ->
            decoration.divider?.let { displayOffset(decoration.construct.first) to it }
        }
    }

    fun displayCodeSurfaces(selection: TextRange): List<ComposerCodeSurface> {
        prepare(selection)
        return visible.mapNotNull { decoration ->
            val surface = decoration.codeSurface ?: return@mapNotNull null
            val start = displayOffset(surface.first)
            val end = displayOffset(surface.last + 1)
            if (start == end) return@mapNotNull null
            val body = decoration.styleRange?.let { it.last + 1 } ?: surface.first
            ComposerCodeSurface(
                range = TextRange(start, end),
                label = decoration.label,
                bodyStart = displayOffset(body),
                hasHeader = decoration.reveal.first >= 0,
                hasClosing = !decoration.reveal.isEmpty() && decoration.reveal.last <= source.length,
                editing = decoration.rawOnly,
            )
        }
    }

    fun displayCodeLines(selection: TextRange): List<ComposerCodeLine> {
        prepare(selection)
        return visible.mapNotNull { decoration ->
            val number = decoration.lineNumber ?: return@mapNotNull null
            ComposerCodeLine(displayOffset(decoration.construct.first), number)
        }
    }

    /** Source range of the link chip that starts at [offset], for atomic deletion and caret jumps. */
    fun linkStartingAt(offset: Int): IntRange? =
        decorations.firstOrNull { it.link && it.construct.first == offset }?.construct

    /** Source range of the link chip that ends at [offset], for atomic deletion and caret jumps. */
    fun linkEndingAt(offset: Int): IntRange? =
        decorations.firstOrNull { it.link && it.construct.last + 1 == offset }?.construct

    /** Maps a source offset to the transformed text, matching the reveal rule of [transformOutput]. */
    fun displayOffset(sourceOffset: Int, selection: TextRange): Int {
        prepare(selection)
        return displayOffset(sourceOffset).coerceIn(0, source.length - shifts.last())
    }

    fun visibleRange(range: TextRange, previous: TextRange, pointerDown: Boolean = false): TextRange {
        prepare(previous)
        var start = range.min
        var end = range.max
        val projected = TextRange(displayOffset(start), displayOffset(end))
        val visibleRange = projected.takeIf { pointerDown || !it.collapsed }
        // Adjacent syntax (e.g. the heading and bold prefixes in "## **title**") can
        // collapse onto the same visual stop. Walk inwards from each end of the selection.
        for (decoration in visible) {
            val marker = decoration.construct
            if (marker.first > start) break
            if (marker.first == start && decoration.skipMarker(visibleRange)) start = marker.last + 1
        }
        if (visibleRange?.collapsed == true) return TextRange(start)
        for (decoration in visible.asReversed()) {
            val marker = decoration.construct
            if (marker.last + 1 == end && decoration.skipMarker(visibleRange)) end = marker.first
        }
        return range.trimmed(start, end, previous.end)
    }

    private fun TextRange.trimmed(first: Int, last: Int, caret: Int): TextRange = when {
        first >= last -> TextRange(if (caret <= min) min else max)
        reversed -> TextRange(last, first)
        else -> TextRange(first, last)
    }

    private fun MarkdownDecoration.skipMarker(projected: TextRange?): Boolean {
        if (construct.isEmpty() || text.isNotEmpty()) return false
        val opening = construct.first == reveal.first
        return when {
            projected == null -> true
            // A click belongs on the text side of either delimiter, independent of the previous caret.
            projected.collapsed -> opening
            // A selection extending past the entire construct must include both delimiters.
            opening -> projected.max <= displayOffset(reveal.last)
            construct.last + 1 == reveal.last -> projected.min >= displayOffset(reveal.first)
            else -> true
        }
    }

    fun sourceOffset(displayOffset: Int, selection: TextRange): Int {
        prepare(selection)
        for ((index, decoration) in visible.withIndex()) {
            val start = decoration.construct.first - shifts[index]
            if (displayOffset < start + decoration.text.length) {
                return if (displayOffset < start) displayOffset + shifts[index] else decoration.construct.first
            }
        }
        return (displayOffset + shifts.last()).coerceIn(0, source.length)
    }

    private fun displayOffset(sourceOffset: Int): Int {
        var low = 0
        var high = visible.size
        while (low < high) {
            val mid = (low + high) / 2
            if (constructStarts[mid] < sourceOffset) low = mid + 1 else high = mid
        }
        val index = low - 1
        if (index < 0) return sourceOffset
        val decoration = visible[index]
        return if (sourceOffset <= decoration.construct.last) {
            decoration.construct.first - shifts[index]
        } else {
            sourceOffset - shifts[index + 1]
        }
    }

    private fun prepare(selection: TextRange) {
        val active = pressedSelection() ?: selection
        if (active == preparedSelection) return
        preparedSelection = active
        visible = hidden(active)
        constructStarts = IntArray(visible.size) { visible[it].construct.first }
        shifts = IntArray(visible.size + 1)
        visible.forEachIndexed { index, decoration ->
            shifts[index + 1] = shifts[index] + decoration.construct.length - decoration.text.length
        }
        breaks = paragraphBreaks()
        display = null
    }

    private fun paragraphBreaks(): List<TextRange> = buildList {
        val endOffset = source.length - shifts.last()
        fun boundary(offset: Int) {
            if (source.getOrNull(offset - 1) != '\n' || displayOffset(offset) >= endOffset) return
            val end = displayOffset(offset)
            if (lastOrNull()?.end == end) return
            val length = if (source.getOrNull(offset - 2) == '\r') 2 else 1
            if (end >= length) add(TextRange(end - length, end))
        }
        for (decoration in visible) {
            if (decoration.paragraph == null) continue
            val range = decoration.styleRange ?: continue
            boundary(range.first)
            boundary(range.last + 1)
        }
    }

    private fun buildDisplayText(): String = if (shifts.size == 1) source else {
        buildString(source.length - shifts.last()) {
            var from = 0
            for (decoration in visible) {
                val construct = decoration.construct
                if (construct.isEmpty() && decoration.text.isEmpty()) continue
                append(source, from, construct.first)
                append(decoration.text)
                from = construct.last + 1
            }
            append(source, from, source.length)
            for (range in breaks) for (index in range.start until range.end) set(index, ' ')
        }
    }

    private fun closestConstruct(caret: Int): IntRange? {
        var inside: IntRange? = null
        var boundary: IntRange? = null
        for (decoration in decorations) {
            val span = decoration.reveal
            if (caret !in span) continue
            // Past an inner delimiter the user is back in its parent. Reveal the
            // parent before the next arrow can skip its hidden link destination.
            if (caret == span.first || caret == span.last) {
                if (span in inlineCodeEdges) continue
                if (boundary == null || span.length < boundary.length) boundary = span
            } else if (inside == null || span.length < inside.length) {
                inside = span
            }
        }
        return inside ?: boundary
    }

    private fun hidden(selection: TextRange): List<MarkdownDecoration> {
        val selected = mutableListOf<MarkdownDecoration>()
        val active = if (editing && selection.collapsed) closestConstruct(selection.end) else null
        var lastReplacement: MarkdownDecoration? = null
        for (decoration in decorations) {
            val reveal = decoration.reveal
            val revealedBySelection = if (selection.collapsed) {
                reveal == active
            } else editing && reveal.intersects(selection)
            // The IME owns this range until it commits; its text must stay at the source offsets.
            val revealed = revealedBySelection || composition?.let(reveal::intersects) == true
            if (revealed != decoration.rawOnly || lastReplacement?.overlaps(decoration) == true) continue
            // A source-only style has no replacement. Insertions at the same source
            // offset, if any, must precede the replacement that consumes that offset.
            if (decoration.construct.isEmpty() && decoration.text.isNotEmpty() &&
                lastReplacement?.construct?.first == decoration.construct.first
            ) continue
            selected += decoration
            if (!decoration.construct.isEmpty()) lastReplacement = decoration
        }
        return selected
    }
}

private val IntRange.length: Int get() = last - first + 1

private fun IntRange.intersects(range: TextRange): Boolean =
    !isEmpty() && range.min <= last && range.max > first

private fun MarkdownDecoration.overlaps(other: MarkdownDecoration): Boolean =
    construct.first <= other.construct.last && other.construct.first <= construct.last

private const val LinkChipLead = "\u2003\u2003"
internal const val CodeBlockLabel = "Код"

@file:Suppress("TooManyFunctions")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.LocalPromptLink
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline

/**
 * Replaces (or styles) a Markdown construct while keeping the source in the field.
 *
 * [construct] is the source range to replace with [text]. When [styleRange] is set, [style] is
 * applied to that source range instead of the replacement. [reveal] is the range that shows the
 * raw Markdown when the caret is inside it.
 */
internal data class MarkdownDecoration(
    val construct: IntRange,
    val text: String,
    val style: SpanStyle? = null,
    val styleRange: IntRange? = null,
    val reveal: IntRange = construct,
    val link: Boolean = false,
    val codeSurface: IntRange? = null,
    val highlights: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
    val rawOnly: Boolean = false,
    val inline: Boolean = false,
    val lineNumber: Int? = null,
    val label: String? = null,
    val splitAfterMarker: Boolean = false,
)

/** A previewed code line: its position in the displayed text and the number shown in the gutter. */
internal class ComposerCodeLine(val offset: Int, val number: Int)

/** A previewed fence: its displayed range and the label painted in the header band. */
internal class ComposerCodeSurface(val range: TextRange, val label: String?)

internal fun ReplyDocument.markdownDecorations(
    source: String,
    headingStyle: (Int) -> SpanStyle = { SpanStyle(fontWeight = FontWeight.SemiBold) },
    codeStyle: TextStyle = TextStyle(fontFamily = FontFamily.Monospace),
    chipStyle: SpanStyle = SpanStyle(fontWeight = FontWeight.Medium, color = AuroraColors.DesktopPrimaryAction),
    ink: AuroraRichInk = MessageRichInk,
    codeGeometry: ComposerCodeGeometry? = null,
): List<MarkdownDecoration> {
    val grouped = linkedMapOf<IntRange, MutableList<ReplyInline>>()
    val snippets = if ("](" in source) {
        LocalPromptLink.findInComposer(source).filter(LocalPromptLink::snippet).associateBy(LocalPromptLink::range)
    } else emptyMap()
    collectInlines(blocks).forEach { inline ->
        val construct = inline.constructRange ?: return@forEach
        // GFM may parse a footnote reference as a relative attachment link.
        if (source.startsWith("[^", construct.first)) return@forEach
        grouped.getOrPut(construct) { mutableListOf() } += inline
    }
    val inlineDecorations = grouped.mapNotNull { (construct, inlines) ->
        snippets[construct]?.let { return@mapNotNull it.promptLinkDecoration(chipStyle) }
        val text = inlines.joinToString("") { it.text }
        text.takeIf(String::isNotEmpty)?.let {
            val link = inlines.any(ReplyInline::attachmentReference)
            val inlineCode = inlines.singleOrNull()?.code == true && source.getOrNull(construct.last) == '`'
            MarkdownDecoration(
                construct = construct,
                text = if (link) "$LinkChipLead$text\u00A0" else text,
                style = chipStyle.takeIf { link },
                // Keep the closing tick editable until the caret moves past its boundary.
                reveal = if (inlineCode) construct.first..(construct.last + 1) else construct,
                link = link,
                inline = !link,
                highlights = if (link) emptyList() else inlines.inlineStyles(
                    codeStyle.fontFamily ?: FontFamily.Monospace, ink,
                ),
            )
        }
    }
    val blockDecorations = mutableListOf<MarkdownDecoration>()
    collectBlockDecorations(blocks, source, headingStyle, blockDecorations) { block ->
        codeDecorations(block, source, codeStyle, codeGeometry, blockDecorations)
    }
    return (inlineDecorations + blockDecorations).sortedBy { it.construct.first }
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
    out: MutableList<MarkdownDecoration>,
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
                listDecorations(block, source, out)
                block.items.forEach { collectBlockDecorations(it, source, headingStyle, out, code) }
            }
            is ReplyBlock.Quote -> collectBlockDecorations(block.blocks, source, headingStyle, out, code)
            is ReplyBlock.Code -> code(block)
            is ReplyBlock.Table -> tableDecoration(block, FontFamily.Monospace)?.let(out::add)
            is ReplyBlock.Paragraph, is ReplyBlock.Diagram, is ReplyBlock.Rule -> Unit
        }
    }
}

@Suppress("ReturnCount")
private fun headingDecoration(
    block: ReplyBlock.Heading,
    source: String,
    headingStyle: (Int) -> SpanStyle,
): MarkdownDecoration? {
    val marker = block.markerRange
        ?.takeIf { !it.isEmpty() && it.first in source.indices && it.last < source.length } ?: return null
    val reveal = block.revealRange ?: return null
    val first = block.text.firstOrNull()?.originalRange?.first ?: return null
    val last = block.text.lastOrNull()?.originalRange?.last ?: return null
    if (first > last || last !in source.indices) return null
    val atx = marker.first == reveal.first
    val activeLineEnd = source.indexOf('\n', last + 1).let { if (it < 0) source.length else it }
    return MarkdownDecoration(
        construct = marker,
        text = if (atx) "" else "\n",
        style = headingStyle(block.level),
        styleRange = first..last,
        reveal = reveal.first..(if (atx) activeLineEnd else reveal.last + 1),
    )
}

private fun listDecorations(
    block: ReplyBlock.ListBlock,
    source: String,
    out: MutableList<MarkdownDecoration>,
) {
    block.itemMarkers.forEachIndexed { index, item ->
        if (item == null) return@forEachIndexed
        val marker = item.markerRange
        if (marker.first !in source.indices || marker.last >= source.length || marker.first > marker.last) {
            return@forEachIndexed
        }
        val text = source.substring(marker.first, marker.last + 1)
        val trimmed = text.trimStart()
        if (!isListMarker(trimmed)) return@forEachIndexed
        val leading = text.takeWhile { it == ' ' || it == '\t' }
        val checked = block.checked.getOrNull(index)
        val symbol = when {
            checked != null -> if (checked) "☑ " else "☐ "
            block.ordered -> trimmed
            else -> "• "
        }
        val replacement = (leading + symbol).padEnd(text.length).take(text.length)
        out += MarkdownDecoration(
            construct = marker,
            text = replacement,
            style = SpanStyle(fontWeight = FontWeight.SemiBold),
            reveal = item.revealRange,
        )
    }
}

private fun isListMarker(marker: String): Boolean =
    marker.startsWith("- ") || marker.startsWith("* ") || marker.startsWith("+ ") ||
        marker.firstOrNull()?.isDigit() == true

private fun pendingFenceStyles(
    source: String,
    opening: IntRange,
    content: IntRange,
    codeStyle: TextStyle,
    geometry: ComposerCodeGeometry?,
): List<MarkdownDecoration> = buildList {
    if (geometry == null || source.getOrNull(content.first - 1) != '\n') return@buildList
    // Reserve the same header and body metrics before the final tick is entered. Leave
    // the current line editable as ordinary text because it may become the closing marker.
    add(MarkdownDecoration(
        construct = opening.first until opening.first,
        text = "",
        style = geometry.header,
        styleRange = opening.first until content.first,
        reveal = IntRange.EMPTY,
    ))
    val end = source.lastIndexOf('\n', content.last)
    if (end > content.first) {
        add(MarkdownDecoration(
            construct = content.first until content.first,
            text = "",
            style = codeStyle.toSpanStyle(),
            styleRange = content.first until end,
            reveal = IntRange.EMPTY,
        ))
    }
}

@Suppress("ReturnCount")
private fun codeDecorations(
    block: ReplyBlock.Code,
    source: String,
    codeStyle: TextStyle,
    geometry: ComposerCodeGeometry?,
    out: MutableList<MarkdownDecoration>,
) {
    val opening = block.openingFence ?: return
    val content = block.contentRange ?: return
    val closing = block.closingFence
    if (closing == null) {
        out += pendingFenceStyles(source, opening, content, codeStyle, geometry)
        return
    }
    val codeSpanStyle = codeStyle.toSpanStyle()
    val openEnd = content.first
    val closeEnd = closing.last + 1
    val labelStart = source.fenceLabelStart(opening)
    val closeLine = source.substring(closing.first, closeEnd)
    val closeMarkerEnd = closing.first + closeLine.trimEnd(' ', '\t').length
    val reveal = opening.first..closeMarkerEnd
    val bodyEnd = if (content.isEmpty()) content.first else {
        var end = content.last + 1
        if (source.getOrNull(end - 1) == '\n') end--
        if (source.getOrNull(end - 1) == '\r') end--
        end
    }
    val codeRange = content.first until bodyEnd
    val bodyOnOpeningLine = block.openingLineCodeRange(source)
    // Style the complete retained break, including CR in a CRLF document.
    val openBreak = if (source.getOrNull(openEnd - 2) == '\r') openEnd - 2 else openEnd - 1
    val header = geometry?.header
    val label = if (bodyOnOpeningLine != null) CodeBlockLabel else block.language ?: CodeBlockLabel
    out += MarkdownDecoration(
        // The label is painted in the band, never typed, so the info string keeps its source offsets.
        construct = opening.first until (labelStart ?: opening.last + 1),
        text = if (bodyOnOpeningLine != null) "\n" else "",
        style = header,
        styleRange = if (bodyOnOpeningLine == null) openBreak until openEnd else null,
        reveal = reveal,
        codeSurface = opening.first until closeMarkerEnd,
        label = label,
    )
    if (header != null) {
        out += MarkdownDecoration(
            construct = opening.first until opening.first,
            text = "",
            style = header,
            styleRange = opening.first until (bodyOnOpeningLine?.first ?: openEnd),
            splitAfterMarker = bodyOnOpeningLine != null,
            reveal = reveal,
            rawOnly = true,
        )
    }
    if (labelStart != null && bodyOnOpeningLine == null) {
        out += MarkdownDecoration(
            // The painted label replaces the info string, the same text the message's toolbar shows.
            construct = labelStart until openBreak,
            text = "",
            reveal = reveal,
        )
    }
    if (bodyOnOpeningLine != null) {
        val body = MarkdownDecoration(
            construct = bodyOnOpeningLine.first until bodyOnOpeningLine.first,
            text = "",
            style = codeSpanStyle,
            styleRange = bodyOnOpeningLine,
            reveal = reveal,
        )
        out += body.copy(rawOnly = true)
        out += body.copy(lineNumber = 1)
    } else {
        out += block.codeLineDecorations(source, codeRange, codeSpanStyle, reveal)
        out += block.codeLineDecorations(source, codeRange, codeSpanStyle, reveal, rawOnly = true)
    }
    out += MarkdownDecoration(
        // Only the markers disappear; the closing line stays as the block's bottom inset.
        construct = closing.first until closeMarkerEnd,
        text = "",
        reveal = reveal,
    )
}

private fun ReplyBlock.Code.codeLineDecorations(
    source: String,
    range: IntRange,
    style: SpanStyle,
    reveal: IntRange,
    rawOnly: Boolean = false,
): List<MarkdownDecoration> = buildList {
    // The editable source retains its metrics when the final backtick makes the syntax valid.
    var start = range.first
    var lineIndex = 0
    while (start <= range.last) {
        val next = source.indexOf('\n', start).let { if (it < 0) source.length else it }
        val end = minOf(next, range.last + 1)
        val textEnd = if (end > start && source[end - 1] == '\r') end - 1 else end
        if (start < textEnd) {
            val lineSource = lines.getOrNull(lineIndex)
            val syntaxStart = textEnd - (lineSource?.text?.length ?: 0)
            val highlights = if (lineSource != null && syntaxStart >= start &&
                source.startsWith(lineSource.text, syntaxStart)
            ) {
                val offset = syntaxStart - start
                lineSource.highlights.map {
                    val highlight = it.kind.codeHighlightStyle
                    val span = if (rawOnly) SpanStyle(color = highlight.color) else highlight
                    AnnotatedString.Range(span, offset + it.start, offset + it.end)
                }
            } else emptyList()
            add(MarkdownDecoration(
                construct = start until start,
                text = "",
                style = style,
                styleRange = start until textEnd,
                reveal = reveal,
                highlights = highlights,
                rawOnly = rawOnly,
                lineNumber = if (rawOnly) null else lineIndex + 1,
            ))
        } else if (!rawOnly) {
            add(MarkdownDecoration(
                construct = start until start,
                text = "",
                styleRange = start until (start + 1).coerceAtMost(source.length),
                reveal = reveal,
                lineNumber = if (rawOnly) null else lineIndex + 1,
                rawOnly = rawOnly,
            ))
        }
        lineIndex++
        start = next + 1
    }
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

private fun List<ReplyInline>.inlineStyles(
    codeFont: FontFamily,
    ink: AuroraRichInk,
): List<AnnotatedString.Range<SpanStyle>> = buildList {
    var offset = 0
    for (inline in this@inlineStyles) {
        val end = offset + inline.text.length
        if (end > offset && (inline.bold || inline.italic || inline.strike || inline.code || inline.url != null)) {
            val base = inline.replyInlineSpanStyle(codeFont)
            val decoration = when {
                inline.url == null -> base.textDecoration
                inline.strike -> TextDecoration.Underline + TextDecoration.LineThrough
                else -> TextDecoration.Underline
            }
            add(AnnotatedString.Range(base.copy(
                textDecoration = decoration,
                color = if (inline.url == null) Color.Unspecified else ink.link,
                background = if (inline.code) ink.codeBackground else Color.Unspecified,
            ), offset, end))
        }
        offset = end
    }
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
    private val pressedSelection: () -> TextRange? = { null },
) : OutputTransformation {

    private var preparedSelection: TextRange? = null
    private var visible: List<MarkdownDecoration> = listOf()
    private var constructStarts = IntArray(0)
    private var shifts = IntArray(1)
    private var display: String? = null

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
        var paragraphStart = 0
        for (decoration in visible) {
            val range = decoration.styleRange
            val start = displayOffset(range?.first ?: decoration.construct.first)
            val end = if (range == null) start + decoration.text.length else displayOffset(range.last + 1)
            if (start < end) {
                decoration.style?.let { addStyle(it, start, end) }
                if (decoration.splitAfterMarker) {
                    // Mirror the preview's inserted break without editing the raw source.
                    // A paragraph per physical line would add extra rows around each newline.
                    addStyle(ParagraphStyle(), paragraphStart, end)
                    paragraphStart = end
                }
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

    fun displayCodeSurfaces(selection: TextRange): List<ComposerCodeSurface> {
        prepare(selection)
        return visible.mapNotNull { decoration ->
            val surface = decoration.codeSurface ?: return@mapNotNull null
            val start = displayOffset(surface.first)
            val end = displayOffset(surface.last + 1)
            TextRange(start, end).takeUnless(TextRange::collapsed)
                ?.let { ComposerCodeSurface(it, decoration.label) }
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
        return displayOffset(sourceOffset)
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
        val active = if (selection.collapsed) pressedSelection() ?: selection else selection
        if (active == preparedSelection) return
        preparedSelection = active
        visible = hidden(active)
        constructStarts = IntArray(visible.size) { visible[it].construct.first }
        shifts = IntArray(visible.size + 1)
        visible.forEachIndexed { index, decoration ->
            shifts[index + 1] = shifts[index] + decoration.construct.length - decoration.text.length
        }
        display = null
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
        }
    }

    private fun hidden(selection: TextRange): List<MarkdownDecoration> {
        val selected = mutableListOf<MarkdownDecoration>()
        var lastReplacement: MarkdownDecoration? = null
        val selectedLines = if (selection.collapsed) selection else {
            val start = if (selection.min == 0) 0 else source.lastIndexOf('\n', selection.min - 1) + 1
            val end = source.indexOf('\n', selection.max - 1).let { if (it < 0) source.length else it }
            TextRange(start, end)
        }
        for (decoration in decorations) {
            val reveal = decoration.reveal
            val active = if (decoration.inline) selectedLines else selection
            val revealedBySelection = if (selection.collapsed) active.end in reveal else reveal.intersects(active)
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
internal const val ComposerCodeInsetChar = '\u2003'
internal const val CodeBlockLabel = "Код"
private const val ComposerCodeInset = "$ComposerCodeInsetChar"

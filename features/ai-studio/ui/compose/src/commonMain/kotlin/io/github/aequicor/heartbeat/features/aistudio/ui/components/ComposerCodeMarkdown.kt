package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceColorsRoles

internal fun codeDecorations(
    block: ReplyBlock.Code,
    source: String,
    codeStyle: TextStyle,
    geometry: ComposerMarkdownGeometry?,
    out: MutableList<MarkdownDecoration>,
    colors: WorkspaceColorsRoles = WorkspaceColors,
) {
    val opening = block.openingFence
    val content = block.contentRange
    if (opening == null || content == null) return
    val sameLine = block.openingLineCodeRange(source)
    val bodyStart = sameLine?.first ?: content.first
    val closing = block.closingFence
    val hasBody = sameLine != null || source.getOrNull(bodyStart - 1) == '\n'
    if (geometry != null && hasBody) {
        // The parser starts nested fences after the list or quotation prefix.
        // Keep that indentation in the header instead of creating an empty paragraph.
        geometry.layoutCode(block, source, source.lineAt(opening.first), bodyStart, out, colors)
    }
    if (closing == null) return
    val markerEnd = closing.first + source.substring(closing).trimEnd(' ', '\t').length
    val reveal = opening.first..markerEnd
    val header = block.codeHeader(source, reveal, bodyStart, sameLine != null, geometry != null)
    out += header
    if (geometry != null) {
        // Keep the same surface and gutter while the actual syntax is being edited.
        out += header.copy(
            construct = opening.first until opening.first, text = "", label = null, rawOnly = true,
        )
    }
    val lineReveal = if (geometry == null) reveal else IntRange.EMPTY
    if (sameLine != null) {
        out += MarkdownDecoration(
            construct = sameLine.first until sameLine.first, text = "", style = codeStyle.toSpanStyle(),
            styleRange = sameLine, lineNumber = 1, reveal = lineReveal,
        )
    } else {
        out += block.codeLineDecorations(source, content, codeStyle.toSpanStyle(), lineReveal, colors)
    }
    out += MarkdownDecoration(
        construct = (source.fenceMarkerStart(closing) ?: closing.first) until markerEnd,
        text = "",
        reveal = reveal,
    )
}

private fun ReplyBlock.Code.codeHeader(
    source: String,
    reveal: IntRange,
    bodyStart: Int,
    sameLine: Boolean,
    styled: Boolean,
): MarkdownDecoration {
    val openBreak = if (source.getOrNull(bodyStart - 2) == '\r') bodyStart - 2 else bodyStart - 1
    // Keep the language in the editable layout, so a click or double-click targets its letters.
    val labelStart = if (styled && !sameLine) openingFence?.let(source::fenceLabelStart) else null
    val prefixEnd = if (sameLine) bodyStart else labelStart ?: openBreak
    val lineStart = source.lineAt(reveal.first)
    return MarkdownDecoration(
        construct = reveal.first until prefixEnd,
        text = when {
            !sameLine -> ""
            styled -> " "
            else -> "\n"
        },
        reveal = reveal,
        codeSurface = lineStart until reveal.last,
        styleRange = lineStart until bodyStart,
        label = when {
            labelStart != null -> null
            sameLine -> CodeBlockLabel
            else -> openingFenceInfo(source) ?: language ?: CodeBlockLabel
        },
    )
}

private fun ReplyBlock.Code.codeLineDecorations(
    source: String,
    range: IntRange,
    style: SpanStyle,
    reveal: IntRange,
    colors: WorkspaceColorsRoles,
): List<MarkdownDecoration> = buildList {
    var start = range.first
    var index = 0
    while (start <= range.last) {
        val newline = source.indexOf('\n', start)
        val next = if (newline < 0) range.last + 1 else minOf(newline, range.last + 1)
        val end = if (next > start && source[next - 1] == '\r') next - 1 else next
        val line = lines.getOrNull(index)
        val syntaxStart = end - (line?.text?.length ?: 0)
        val highlights = if (line != null && syntaxStart >= start && source.startsWith(line.text, syntaxStart)) {
            val shift = syntaxStart - start
            line.highlights.map {
                AnnotatedString.Range(it.kind.codeHighlightStyle(colors), shift + it.start, shift + it.end)
            }
        } else listOf()
        add(MarkdownDecoration(
            construct = start until start,
            text = "",
            style = style,
            styleRange = start until maxOf(end, start + 1),
            reveal = reveal,
            highlights = highlights,
            lineNumber = index + 1,
        ))
        index++
        start = next + 1
    }
}

private fun ComposerMarkdownGeometry.layoutCode(
    block: ReplyBlock.Code,
    source: String,
    opening: Int,
    body: Int,
    out: MutableList<MarkdownDecoration>,
    colors: WorkspaceColorsRoles,
) {
    val closing = block.closingFence
    val end = closing?.let { source.afterLine(it.first) } ?: source.length
    val blankLine = closing == null && source.endsWith('\n')
    val lineCount = block.lines.size + if (blankLine) 1 else 0
    codeParagraphs(opening, body, end, lineCount, out)
    if (closing == null) {
        // The pending fence is still literal text. Give it the same local surface and
        // columns while typing, without hiding anything or synthesising a closing fence.
        out += MarkdownDecoration(
            construct = opening until opening,
            text = "",
            styleRange = opening until body,
            codeSurface = opening until end,
            reveal = IntRange.EMPTY,
        )
        val rows = block.codeLineDecorations(source, body until end, codeStyle.toSpanStyle(), IntRange.EMPTY, colors)
        out += rows
        if (blankLine) out += emptyCodeLine(end, rows.size + 1)
    }
}

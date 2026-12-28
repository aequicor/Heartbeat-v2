package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextLayoutResult

/** Read actual rows, including ParagraphStyle boundaries, in non-wrapping fixtures. */
internal fun TextLayoutResult.renderedLines(): String = (0 until lineCount).joinToString("\n") { line ->
    val raw = layoutInput.text.text
    // Skia may point the last empty line at its preceding newline.
    fun startOf(index: Int) = if (index == lineCount || (index == lineCount - 1 && raw.endsWith('\n'))) {
        raw.length
    } else getLineStart(index)
    val start = startOf(line)
    val end = startOf(line + 1)
    val crlf = "\r\n" in raw
    val row = raw.substring(start, end)
    when {
        line == lineCount - 1 -> row
        row.endsWith('\n') -> row.removeSuffix("\n").removeSuffix("\r")
        crlf && row.endsWith("  ") -> row.dropLast(2)
        else -> row.removeSuffix(" ")
    }
}

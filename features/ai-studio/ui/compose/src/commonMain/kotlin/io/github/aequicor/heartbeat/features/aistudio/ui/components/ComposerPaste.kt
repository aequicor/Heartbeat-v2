package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal fun TextFieldValue.replaceSelection(replacement: String): TextFieldValue {
    val start = selection.min
    return TextFieldValue(
        text = text.replaceRange(start, selection.max, replacement),
        selection = TextRange(start + replacement.length),
    )
}

internal fun TextFieldValue.insertPasted(markdown: String): TextFieldValue {
    val fragment = markdown.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (fragment.isEmpty()) return this
    val before = text.substring(0, selection.min)
    val after = text.substring(selection.max)
    val block = fragment.isBlockMarkdown()
    val leading = if (block && before.isNotBlank()) before.blockSeparator() else ""
    val trailing = if (block && after.isNotBlank()) after.separatorBeforeText() else ""
    return replaceSelection(leading + fragment + trailing)
}

private fun String.isBlockMarkdown(): Boolean =
    contains("\n\n") || lineSequence().firstOrNull { it.isNotBlank() }?.startsWithBlockMarker() == true

private fun String.startsWithBlockMarker(): Boolean {
    val line = trimStart()
    return headingMarker.containsMatchIn(line) ||
        listMarker.containsMatchIn(line) ||
        fencePrefix.containsMatchIn(line) ||
        line.startsWith(">") ||
        line.startsWith("|") ||
        line in ruleLines
}

private fun String.blockSeparator(): String = when {
    endsWith("\n\n") -> ""
    endsWith("\n") -> "\n"
    else -> "\n\n"
}

private fun String.separatorBeforeText(): String = when {
    startsWith("\n\n") -> ""
    startsWith("\n") -> "\n"
    else -> "\n\n"
}

private val headingMarker = Regex("""^#{1,6}(\s|$)""")
private val listMarker = Regex("""^([-*+]|\d{1,9}[.)])\s""")
private val fencePrefix = Regex("""^(```|~~~)""")
private val ruleLines = setOf("---", "***", "___")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences.Category
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences.Entry
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.LocalPromptLink

internal data class PromptReferenceQuery(
    val start: Int,
    val end: Int,
    val query: String,
    val snippetsAndSkills: Boolean,
) {

    fun replace(field: TextFieldValue, reference: Entry): TextFieldValue {
        val label = reference.name.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
            .replace('\n', ' ').replace('\r', ' ')
        val uri = reference.uri.replace("<", "%3C").replace(">", "%3E").replace("\n", "%0A").replace("\r", "%0D")
        val separator = if (end == field.text.length) " " else ""
        val link = "[$label](<$uri>)$separator"
        val text = field.text.replaceRange(start, end, link)
        var caret = start + link.length
        if (reference.category != Category.Snippet) return TextFieldValue(text, TextRange(caret))

        val updated = StringBuilder(text)
        val previous = LocalPromptLink.findInComposer(text).filter { it.snippet && it.range.first != start }
        for (entry in previous.toList().asReversed()) {
            val after = entry.range.last + 1
            val removalEnd = if (text.getOrNull(after) == ' ') after + 1 else after
            updated.deleteRange(entry.range.first, removalEnd)
            if (entry.range.first < start) caret -= removalEnd - entry.range.first
        }
        return TextFieldValue(updated.toString(), TextRange(caret))
    }
}

internal fun TextFieldValue.promptReferenceQuery(): PromptReferenceQuery? {
    if (!selection.collapsed || composition != null) return null
    return referenceQuery("@") ?: referenceQuery("#№")
}

private fun TextFieldValue.referenceQuery(triggers: String): PromptReferenceQuery? {
    val snippetsAndSkills = triggers != "@"
    val caret = selection.end
    var start = caret
    while (start > 0 && text[start - 1].isQueryCharacter(snippetsAndSkills)) start--
    val at = start - 1
    val trigger = text.getOrNull(at) ?: return null
    if (trigger !in triggers) return null
    val before = text.getOrNull(at - 1)
    if (before != null && !before.isWhitespace() && before != QuoteCharacter && before !in "([{") return null
    var end = caret
    while (end < text.length && text[end].isQueryCharacter(snippetsAndSkills)) end++
    // A reference can be selected in the middle of a partially typed name.
    return PromptReferenceQuery(at, end, text.substring(start, caret), snippetsAndSkills)
}

private fun Char.isQueryCharacter(snippetsAndSkills: Boolean): Boolean =
    !isWhitespace() && this != QuoteCharacter && this !in "@[](){}<>,;!?" && (!snippetsAndSkills || this !in "#№")

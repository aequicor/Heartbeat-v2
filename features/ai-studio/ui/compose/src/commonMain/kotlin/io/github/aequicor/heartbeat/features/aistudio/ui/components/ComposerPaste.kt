package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown

internal fun TextFieldValue.replaceSelection(replacement: String): TextFieldValue {
    val start = selection.min
    return TextFieldValue(
        text = text.replaceRange(start, selection.max, replacement),
        selection = TextRange(start + replacement.length),
    )
}

// When replacing the whole draft, a Markdown transfer is already a complete
// document. Preserve indentation, line endings and explicit single-line fences.
internal fun TextFieldValue.insertClipboardMarkdown(markdown: String): TextFieldValue =
    if (selection.length == text.length) replaceSelection(markdown) else insertPasted(markdown)

internal fun TextFieldValue.insertPasted(markdown: String): TextFieldValue {
    val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n').trim()
    val codeBlock = if (normalized.startsWith('`') || normalized.startsWith("~~~")) {
        parseReplyMarkdown(normalized).blocks.singleOrNull()
    } else null
    val fencedCode = (codeBlock as? ReplyBlock.Code)?.takeIf { it.closed && it.closingFence != null }?.let { code ->
        code.openingLineCodeRange(normalized)?.let(normalized::substring) ?: code.source.removeSuffix("\n")
    }
    val codeText = fencedCode ?: (codeBlock as? ReplyBlock.Paragraph)?.lines?.singleOrNull()?.singleOrNull()
        ?.takeIf { it.code && it.constructRange == normalized.indices }?.text
    if (codeText != null && ("```" in text || "~~~" in text) &&
        parseReplyMarkdown(text).blocks.codeContaining(selection.min, selection.max) != null
    ) {
        return replaceSelection(codeText)
    }
    // A copied line can include its own terminator before the fence's structural line break.
    val inlineCode = fencedCode?.removeSuffix("\n")?.takeIf { it.isNotBlank() && '\n' !in it }?.asInlineMarkdownCode()
    val fragment = inlineCode ?: normalized
    if (fragment.isEmpty()) return this
    val before = text.substring(0, selection.min)
    val after = text.substring(selection.max)
    val fenced = inlineCode == null && fencePrefix.containsMatchIn(fragment)
    val block = inlineCode == null && (fenced || fragment.isBlockMarkdown())
    val leading = when {
        fenced && before.isNotBlank() -> if (before.endsWith('\n')) "" else "\n"
        block && before.isNotBlank() -> before.blockSeparator()
        text.endsAtClosingFence(selection.min) -> "\n"
        else -> ""
    }
    val trailing = when {
        block && after.isNotBlank() && fragment.endsAtClosingFence(fragment.length) ->
            if (after.startsWith('\n')) "" else "\n"
        block && after.isNotBlank() -> after.separatorBeforeText()
        else -> ""
    }
    // Keep the caret at the end of the inserted fragment, before any separator for existing text.
    val inserted = replaceSelection(leading + fragment + trailing)
    return inserted.copy(selection = TextRange(inserted.selection.end - trailing.length))
}

internal fun String.asInlineMarkdownCode(): String {
    val fence = "`".repeat(longestBacktickRun() + 1)
    val padding = if (startsWith('`') || endsWith('`') ||
        (startsWith(' ') && endsWith(' ') && isNotBlank())
    ) " " else ""
    return "$fence$padding$this$padding$fence"
}

internal fun String.asFencedMarkdownCode(language: String?): String {
    val fence = "`".repeat(maxOf(3, longestBacktickRun() + 1))
    return "$fence${language.orEmpty()}\n$this\n$fence"
}

private fun String.longestBacktickRun(): Int = backticks.findAll(this).maxOfOrNull { it.value.length } ?: 0

@OptIn(ExperimentalFoundationApi::class)
internal val keepComposerFences = InputTransformation {
    if (changes.changeCount != 1) return@InputTransformation
    val previous = changes.getOriginalRange(0)
    val current = changes.getRange(0)
    if (current.collapsed && !previous.collapsed) {
        if (!preserveOpeningFenceBreak(previous)) preserveClosingFenceBreak(previous)
        return@InputTransformation
    }
    if (!previous.collapsed || current.collapsed) return@InputTransformation
    val inserted = asCharSequence().subSequence(current.min, current.max)
    val firstText = inserted.indexOfFirst { it != ' ' && it != '\t' }
    if (firstText < 0 || inserted[firstText] in "\n\r") return@InputTransformation
    val extendsFence = inserted[firstText] in "`~" &&
        inserted.subSequence(firstText, inserted.length).all { it == inserted[firstText] || it.isWhitespace() }
    if (extendsFence) return@InputTransformation
    if (originalText.toString().endsAtClosingFence(previous.min)) {
        replace(current.min, current.min, "\n")
    }
}

private fun TextFieldBuffer.preserveOpeningFenceBreak(deleted: TextRange): Boolean {
    if (!originalSelection.collapsed) return false
    val caret = originalSelection.end
    val backspace = caret == deleted.max
    val source = originalText
    val lineBreak = source.lineBreakAt(if (backspace) caret - 1 else caret) ?: return false
    val breakStart = lineBreak.start
    val breakEnd = lineBreak.end
    if (deleted.min >= breakEnd || deleted.max <= breakStart) return false
    if (!source.toString().protectsFenceBreak(breakStart, breakEnd)) return false
    revertAllChanges()
    return true
}

/** Word shortcuts edit the state directly. Apply the same structural protections before committing. */
internal fun String.protectsComposerBreak(range: TextRange): Boolean {
    if (range.collapsed || lineBreakLengthAt(range.min) != range.length) return false
    val after = getOrNull(range.max)
    val joinsText = after != null && after != '\n' && after != '\r'
    return protectsFenceBreak(range.min, range.max) || joinsText && endsAtClosingFence(range.min)
}

private fun String.protectsFenceBreak(start: Int, end: Int): Boolean {
    val previousStart = lastIndexOf('\n', start - 1) + 1
    val adjacent = fencePrefix.containsMatchIn(substring(previousStart)) || fencePrefix.containsMatchIn(substring(end))
    if (!adjacent || substring(previousStart, start).isBlank()) return false
    val blocks = parseReplyMarkdown(this).blocks
    return blocks.hasOpeningFenceBreak(start, end) || blocks.hasClosingFenceAt(end, end)
}

private fun List<ReplyBlock>.hasOpeningFenceBreak(before: Int, after: Int): Boolean = any { block ->
    when (block) {
        is ReplyBlock.Code -> block.openingFence?.let { it.first == after || it.last + 1 == before } == true
        is ReplyBlock.Quote -> block.blocks.hasOpeningFenceBreak(before, after)
        is ReplyBlock.ListBlock -> block.items.any { it.hasOpeningFenceBreak(before, after) }
        else -> false
    }
}

private fun TextFieldBuffer.preserveClosingFenceBreak(deleted: TextRange) {
    if (!originalSelection.collapsed) return
    val caret = originalSelection.end
    val backspace = deleted.max == caret
    val preceding = originalText.getOrNull(caret - 1)
    if (backspace && (preceding == ' ' || preceding == '\t')) {
        if (deleted.min < caret - 1 && originalText.toString().isAfterClosingFenceWhitespace(caret)) {
            revertAllChanges()
            replace(caret - 1, caret, "")
            selection = TextRange(caret - 1)
        }
        return
    }
    val lineBreak = originalText.lineBreakAt(if (backspace) caret - 1 else caret) ?: return
    val breakStart = lineBreak.start
    val breakEnd = lineBreak.end
    if (!originalText.toString().endsAtClosingFence(breakStart)) return

    // Compose can map deletion of the visible line break over the hidden fence as well.
    // Only remove the break when the next line is empty, so text cannot join the fence.
    val next = originalText.getOrNull(breakEnd)
    revertAllChanges()
    if (next == null || next == '\n' || next == '\r') {
        replace(breakStart, breakEnd, "")
        selection = TextRange(breakStart)
    }
}

private fun CharSequence.lineBreakAt(offset: Int): TextRange? = when (getOrNull(offset)) {
    '\n' -> TextRange(if (getOrNull(offset - 1) == '\r') offset - 1 else offset, offset + 1)
    '\r' -> TextRange(offset, offset + if (getOrNull(offset + 1) == '\n') 2 else 1)
    else -> null
}

internal fun String.isAfterClosingFenceWhitespace(offset: Int): Boolean {
    var boundary = offset
    while (getOrNull(boundary - 1) == ' ' || getOrNull(boundary - 1) == '\t') boundary--
    return boundary < offset && endsAtClosingFence(boundary)
}

internal fun String.caretLeftOfClosingFenceSuffix(offset: Int): Int? {
    val lineBreak = lineBreakAt(offset - 1)
    return when {
        lineBreak?.end == offset && endsAtClosingFence(lineBreak.start) -> lineBreak.start
        isAfterClosingFenceWhitespace(offset) -> offset - 1
        else -> null
    }
}

private fun String.endsAtClosingFence(offset: Int): Boolean {
    val lineStart = if (offset == 0) 0 else lastIndexOf('\n', offset - 1) + 1
    val lineEnd = indexOf('\n', offset).let { if (it < 0) length else it }
    val marker = substring(lineStart, offset).trim()
    if (!closingFence.matches(marker) || substring(offset, lineEnd).isNotBlank()) return false
    return parseReplyMarkdown(this).blocks.hasClosingFenceAt(lineStart, offset)
}

private fun List<ReplyBlock>.hasClosingFenceAt(lineStart: Int, offset: Int): Boolean = any { block ->
    when (block) {
        is ReplyBlock.Code -> block.closingFence?.let { it.first == lineStart && offset <= it.last + 1 } == true
        is ReplyBlock.Quote -> block.blocks.hasClosingFenceAt(lineStart, offset)
        is ReplyBlock.ListBlock -> block.items.any { it.hasClosingFenceAt(lineStart, offset) }
        else -> false
    }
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
private val fencePrefix = Regex("""^(?:`{3,}[^`\n]*|~{3,}[^\n]*)(?:\n|$)""")
private val closingFence = Regex("""(?:`{3,}|~{3,})""")
private val backticks = Regex("`+")
private val ruleLines = setOf("---", "***", "___")

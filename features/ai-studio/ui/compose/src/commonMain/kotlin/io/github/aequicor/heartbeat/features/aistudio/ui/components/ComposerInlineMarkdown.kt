package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline
import org.intellij.markdown.MarkdownElementTypes as Element
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes as GfmElement
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

/**
 * Compose treats a replacement as one cursor stop. Leave the label in the buffer, removing only
 * syntax between the parser's runs. Keep inner delimiters separate from their enclosing link or emphasis.
 */
internal fun List<ReplyInline>.inlineDecorations(
    source: String,
    construct: IntRange,
    monospace: FontFamily,
    ink: AuroraRichInk,
): List<MarkdownDecoration> = buildList {
    val reveal = construct.first..(construct.last + 1)
    val owners = inlineOwners(source, construct, reveal)
    var next = construct.first
    for (run in this@inlineDecorations) {
        val range = run.originalRange ?: return listOf()
        if (range.first < next || range.last > construct.last || range.isEmpty()) return listOf()
        addMarkers(source, next until range.first, owners)
        if (run.hasInlineStyle) {
            val anchor = range.first until range.first
            val owner = if (run.code) owners.ownerAt(range.first) else anchor
            val style = MarkdownDecoration(
                anchor, "", run.composerSpanStyle(monospace, ink), range,
                reveal = owner, inlineCode = run.code, url = run.safeUrl(),
            )
            add(style)
            if (run.code) {
                val surrounding = run.copy(code = false)
                if (surrounding.hasInlineStyle) {
                    add(style.copy(
                        style = surrounding.composerSpanStyle(monospace, ink), rawOnly = true, inlineCode = false,
                    ))
                }
            }
        }
        if (!source.regionMatches(range.first, run.text, 0, run.text.length) ||
            range.last + 1 - range.first != run.text.length
        ) {
            // Entity decoding and newlines in inline code can change the displayed glyph.
            val original = source.substring(range)
            val prefix = original.commonPrefixWith(run.text).length
            val suffix = original.drop(prefix).commonSuffixWith(run.text.drop(prefix)).length
            add(MarkdownDecoration(
                construct = (range.first + prefix)..(range.last - suffix),
                text = run.text.substring(prefix, run.text.length - suffix),
                reveal = reveal,
            ))
        }
        next = range.last + 1
    }
    addMarkers(source, next..construct.last, owners)
}

// The message parser flattens styled runs. Recover the delimiter nesting only for
// compound runs, using the same GFM grammar and the original (including CRLF) offsets.
private fun List<ReplyInline>.inlineOwners(
    source: String,
    construct: IntRange,
    outer: IntRange,
): List<IntRange> {
    val nested = size > 1 || any { run ->
        listOf(run.bold, run.italic, run.code, run.strike, run.url != null).count { it } > 1
    }
    if (!nested) return listOf(outer)
    val owners = mutableListOf(outer)
    val root = MarkdownParser(GFMFlavourDescriptor(), false, CancellationToken.NonCancellable)
        .parseInline(Element.PARAGRAPH, source, construct.first, construct.last + 1)
    fun visit(node: ASTNode) {
        if (node.type in InlineElements) owners += node.startOffset..node.endOffset
        node.children.forEach(::visit)
    }
    visit(root)
    return owners.distinct().sortedBy { it.last - it.first }
}

private val InlineElements = setOf(
    Element.EMPH, Element.STRONG, Element.CODE_SPAN, Element.INLINE_LINK,
    Element.SHORT_REFERENCE_LINK, Element.FULL_REFERENCE_LINK, GfmElement.STRIKETHROUGH,
)

private fun MutableList<MarkdownDecoration>.addMarkers(source: String, gap: IntRange, owners: List<IntRange>) {
    var start = gap.first
    while (start <= gap.last) {
        if (source[start] == '\r' || source[start] == '\n') {
            start++
        } else {
            val owner = owners.ownerAt(start)
            var end = start + 1
            while (end <= gap.last && source[end] !in "\r\n" && owners.ownerAt(end) == owner) end++
            add(MarkdownDecoration(start until end, "", reveal = owner))
            start = end
        }
    }
}

private fun List<IntRange>.ownerAt(index: Int) = first { index >= it.first && index < it.last }

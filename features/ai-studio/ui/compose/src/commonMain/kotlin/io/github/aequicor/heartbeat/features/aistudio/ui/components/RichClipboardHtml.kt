package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser

internal fun List<AnnotatedString>.toClipboardHtml(): String =
    filterNot(AnnotatedString::isEmpty)
        .joinToString("\n") { "<p>${it.toClipboardHtml()}</p>" }

internal fun AnnotatedString.toClipboardHtml(): String {
    if (isEmpty()) return ""
    val styles = Array(length) { ClipboardStyle() }
    for (range in spanStyles) {
        val style = range.item
        val bold = (style.fontWeight?.weight ?: 0) >= FontWeight.SemiBold.weight
        val italic = style.fontStyle == FontStyle.Italic
        val strike = style.textDecoration?.contains(TextDecoration.LineThrough) == true
        for (index in range.start until range.end) {
            styles[index] = styles[index].copy(
                bold = styles[index].bold || bold,
                italic = styles[index].italic || italic,
                strike = styles[index].strike || strike,
            )
        }
    }
    for (range in getStringAnnotations(InlineCodeAnnotation, 0, length)) {
        for (index in range.start until range.end) styles[index] = styles[index].copy(code = true)
    }
    for (range in getLinkAnnotations(0, length)) {
        val url = (range.item as? LinkAnnotation.Url)?.url ?: continue
        for (index in range.start until range.end) styles[index] = styles[index].copy(link = url)
    }
    val html = StringBuilder(length + 32)
    var current = ClipboardStyle()
    for (index in 0 until length) {
        val style = styles[index]
        if (style != current) {
            close(html, current)
            open(html, style)
            current = style
        }
        appendEscaped(html, this[index])
    }
    close(html, current)
    return html.toString()
}

internal fun markdownToClipboardHtml(markdown: String): String {
    if (markdown.isBlank()) return ""
    val flavour = GFMFlavourDescriptor()
    val tree = MarkdownParser(flavour).buildMarkdownTreeFromString(markdown)
    return HtmlGenerator(markdown, tree, flavour, false).generateHtml()
        .replace(bodyOpen, "")
        .replace(bodyClose, "")
        .trim()
}

private fun open(html: StringBuilder, style: ClipboardStyle) {
    style.link?.let { html.append("<a href=\"").append(escapeAttribute(it)).append("\">") }
    if (style.bold) html.append("<strong>")
    if (style.italic) html.append("<em>")
    if (style.strike) html.append("<s>")
    if (style.code) html.append("<code>")
}

private fun close(html: StringBuilder, style: ClipboardStyle) {
    if (style.code) html.append("</code>")
    if (style.strike) html.append("</s>")
    if (style.italic) html.append("</em>")
    if (style.bold) html.append("</strong>")
    if (style.link != null) html.append("</a>")
}

private fun appendEscaped(html: StringBuilder, char: Char) {
    when (char) {
        '&' -> html.append("&amp;")
        '<' -> html.append("&lt;")
        '>' -> html.append("&gt;")
        '"' -> html.append("&quot;")
        '\n' -> html.append("<br>")
        else -> html.append(char)
    }
}

private fun escapeAttribute(value: String): String = buildString(value.length) {
    for (char in value) {
        when (char) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            else -> append(char)
        }
    }
}

private data class ClipboardStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)

private val bodyOpen = Regex("""^<body[^>]*>""", RegexOption.IGNORE_CASE)
private val bodyClose = Regex("""</body>\s*$""", RegexOption.IGNORE_CASE)

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import com.vladsch.flexmark.html2md.converter.ExtensionConversion
import com.vladsch.flexmark.html2md.converter.FlexmarkHtmlConverter
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.nio.charset.StandardCharsets

private const val VersionPrefix = "Version:"
private const val StartFragment = "StartFragment:"
private const val EndFragment = "EndFragment:"
private const val StartHtml = "StartHTML:"
private const val EndHtml = "EndHTML:"
private const val FragmentStartComment = "<!--StartFragment-->"
private const val FragmentEndComment = "<!--EndFragment-->"
private const val HeaderLines = 16

private val imageTag = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val breakArtifact = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val strikeTag = Regex("""<(/?)s(\s[^>]*)?>""", RegexOption.IGNORE_CASE)

private val converter = FlexmarkHtmlConverter.builder().apply {
    set(FlexmarkHtmlConverter.SETEXT_HEADINGS, false)
    set(FlexmarkHtmlConverter.THEMATIC_BREAK, "---")
    set(FlexmarkHtmlConverter.UNORDERED_LIST_DELIMITER, '-')
    set(FlexmarkHtmlConverter.EXT_INLINE_DEL, ExtensionConversion.MARKDOWN)
    set(FlexmarkHtmlConverter.ADD_TRAILING_EOL, false)
}.build()

internal fun htmlToMarkdown(rawHtml: String, plainText: () -> String?): String {
    val fragment = cfHtmlFragment(rawHtml)
    if (fragment.isBlank()) return ""
    val html = strikeTag.replace(imageTag.replace(fragment, "")) { match ->
        if (match.groupValues[1].isEmpty()) "<del>" else "</del>"
    }
    val document = Jsoup.parse(html)
    document.body().standaloneCode()?.codeMarkdown(plainText)?.let { return it }
    // Flexmark indents classless <pre><code>; trimming the clipboard would strip the first indent.
    document.select("pre > code, pre > tt").filter { it.className().isBlank() }.forEach { it.unwrap() }
    return converter.convert(document)
        .replace("\r\n", "\n")
        .lineSequence()
        .filterNot { breakArtifact.matches(it.trim()) }
        .joinToString("\n")
        .trim()
}

private fun Element.standaloneCode(): Element? = generateSequence(this) { node ->
    if (node.tagName() in clipboardWrappers && !node.hasOwnClipboardText()) {
        node.children().filterNot { it.tagName() == "br" }.singleOrNull()
    } else null
}.firstOrNull { it.tagName() in codeElements || it.hasEditorWhitespace() }

private fun Element.codeMarkdown(plainText: () -> String?): String? {
    val editorHtml = hasEditorWhitespace()
    val htmlText = if (editorHtml) (editorLines() ?: wholeText()).replace('\u00A0', ' ') else wholeText()
    val html = htmlText.normalizeLineBreaks()
    if (html.isBlank()) return null
    // Some IDEs append extra HTML breaks and expand tabs for display. Recover the source only
    // when the Unicode text and the HTML describe the same lines.
    val plain = plainText()?.normalizeLineBreaks()?.takeIf {
        if (editorHtml) it.editorCodeForComparison() == html.editorCodeForComparison()
        else it.trim('\n') == html.trim('\n')
    }
    val code = (plain ?: html).removeSuffix("\n")
    val inline = if (plain == null) code.lineSequence().filter(String::isNotBlank).singleOrNull()
    else code.takeUnless { '\n' in it }
    if (inline != null) return inline.asInlineMarkdownCode()
    val lang = (selectFirst("code") ?: this).classNames().firstOrNull { it.startsWith("language-") }
        ?.removePrefix("language-")?.takeIf { it.matches(codeLanguage) }
    return code.asFencedMarkdownCode(lang)
}

// VS Code's syntax-highlighted clipboard represents source lines as divs, with br for empty lines.
private fun Element.editorLines(): String? {
    val lines = children()
    if (hasOwnClipboardText() || lines.isEmpty() || lines.any { it.tagName() !in editorLineElements }) return null
    return lines.joinToString("\n") { line ->
        val text = line.wholeText()
        val emptyLine = line.tagName() == "br" || (text == "\n" && line.children().singleOrNull()?.tagName() == "br")
        if (emptyLine) "" else text
    }
}

private fun Element.hasEditorWhitespace(): Boolean =
    tagName() == "div" && editorWhitespace.containsMatchIn(attr("style"))

private fun Element.hasOwnClipboardText(): Boolean = textNodes().any { it.wholeText.isNotBlank() }

private fun String.normalizeLineBreaks(): String = replace("\r\n", "\n").replace('\r', '\n')

private fun String.editorCodeForComparison(): String = lineSequence()
    .joinToString("\n") { horizontalWhitespace.replace(it, " ").trim(' ') }
    .trim('\n')

private val codeElements = setOf("pre", "code")
private val clipboardWrappers = setOf("body", "div", "p", "span")
private val editorLineElements = setOf("div", "br")
private val editorWhitespace = Regex("""(?:^|;)\s*white-space\s*:\s*pre\s*(?:;|$)""", RegexOption.IGNORE_CASE)
private val horizontalWhitespace = Regex("[ \\t\u00A0]+")
private val codeLanguage = Regex("""[\w+.#-]+""")

/**
 * Extracts the selected fragment from the Windows `HTML Format` payload. Offsets in the
 * CF_HTML header are byte offsets of the UTF-8 payload, while the JVM hands us a `String`.
 */
internal fun cfHtmlFragment(raw: String): String =
    if (!raw.startsWith(VersionPrefix)) {
        raw
    } else {
        byteRange(raw, raw.headerOffset(StartFragment), raw.headerOffset(EndFragment))
            ?: commentFragment(raw)
            ?: byteRange(raw, raw.headerOffset(StartHtml), raw.headerOffset(EndHtml))
            ?: raw
    }

private fun commentFragment(raw: String): String? {
    val start = raw.indexOf(FragmentStartComment)
    val end = raw.indexOf(FragmentEndComment)
    return if (start >= 0 && end > start) {
        raw.substring(start + FragmentStartComment.length, end)
    } else {
        null
    }
}

private fun byteRange(raw: String, start: Int?, end: Int?): String? {
    if (start == null || end == null || start !in 0..end) return null
    val bytes = raw.toByteArray(StandardCharsets.UTF_8)
    return if (end > bytes.size) null else bytes.copyOfRange(start, end).toString(StandardCharsets.UTF_8)
}

private fun String.headerOffset(name: String): Int? =
    lineSequence()
        .take(HeaderLines)
        .firstOrNull { it.startsWith(name) }
        ?.substring(name.length)
        ?.trim()
        ?.toIntOrNull()

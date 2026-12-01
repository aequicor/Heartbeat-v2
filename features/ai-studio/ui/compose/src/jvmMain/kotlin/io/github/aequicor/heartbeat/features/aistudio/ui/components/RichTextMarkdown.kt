package io.github.aequicor.heartbeat.features.aistudio.ui.components

import com.vladsch.flexmark.html2md.converter.ExtensionConversion
import com.vladsch.flexmark.html2md.converter.FlexmarkHtmlConverter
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

internal fun htmlToMarkdown(rawHtml: String): String {
    val fragment = cfHtmlFragment(rawHtml)
    if (fragment.isBlank()) return ""
    val html = strikeTag.replace(imageTag.replace(fragment, "")) { match ->
        if (match.groupValues[1].isEmpty()) "<del>" else "</del>"
    }
    return converter.convert(html)
        .replace("\r\n", "\n")
        .lineSequence()
        .filterNot { breakArtifact.matches(it.trim()) }
        .joinToString("\n")
        .trim()
}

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

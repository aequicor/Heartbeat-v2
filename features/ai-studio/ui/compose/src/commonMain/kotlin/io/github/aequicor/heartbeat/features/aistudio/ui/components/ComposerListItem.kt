package io.github.aequicor.heartbeat.features.aistudio.ui.components

/** Source coordinates of a list marker. Keep entered digits and delimiter, including leading zeros. */
internal class ComposerListItem private constructor(
    val line: Int,
    val quote: String,
    val indent: String,
    val marker: String,
    val space: String,
    val task: String,
) {
    val start = line + quote.length + indent.length
    val content = start + marker.length + space.length + task.length
    val token = marker.dropLast(1)
    var style = when {
        token.isNotEmpty() -> checkNotNull(ComposerListStyle.detect(token))
        task.isNotEmpty() -> ComposerListStyle.Task
        else -> ComposerListStyle.Bullet
    }
    val number get() = style.parse(token)
    val path get() = token.substringBeforeLast('.', "")
    var level = 0
    val checkbox = if (task.isEmpty()) null else start + marker.length + space.length + 1
    val depth = indent.columns()
    val indentSize = marker.length + space.columns()

    // A split can leave the original trailing spaces to the right of the
    // generated prefix. Those spaces belong to the text, even on a blank row.
    fun afterMarker(offset: Int): Boolean {
        val end = if (checkbox != null) checkbox + 2 else start + marker.length
        return offset == content || offset in (end + 1) until content
    }

    fun nextPrefix(): String {
        val next = number?.let { numbered(it + 1) } ?: marker
        val emptyTask = if (task.isEmpty()) "" else "[ ]${task.substringAfter(']')}"
        return quote + indent + next + space.ifEmpty { " " } + emptyTask
    }

    fun numbered(value: Int): String {
        val part = token.substringAfterLast('.')
        val width = if (part.startsWith('0')) part.length else 1
        val valueText = style.format(value) ?: return marker
        val capital = style == ComposerListStyle.Russian && token.first().isUpperCase()
        val text = if (capital) valueText.uppercase() else valueText
        return pathPrefix(path) + text.padStart(width, '0') + marker.last()
    }

    fun continuation() = quote + indent + " ".repeat(content - start)

    companion object {
        private val prefix = Regex(
            """((?:[ \t]{0,3}>[ \t]?)*)([ \t]*)""" +
                """((?:[0-9]{1,9}(?:\.[0-9]{1,9})*|[a-z]{1,2}|[A-Z]{1,2}|[а-яё]{1,2}|[А-ЯЁ]{1,2}|""" +
                """[ivxlcdm]+|[IVXLCDM]+)[.)]|[-*+])""" +
                """([ \t]+|(?=\r?\n|$))(?:(\[[xX ]\])([ \t]+|(?=\r?\n|$)))?""",
        )

        // Numbered captures also work below Android API 26.
        @Suppress("MagicNumber")
        fun at(source: String, line: Int): ComposerListItem? {
            val parts = prefix.matchAt(source, line)?.groupValues ?: return null
            val token = parts[3].dropLast(1)
            return if (token.isNotEmpty() && ComposerListStyle.detect(token) == null) null else ComposerListItem(
                line = line,
                quote = parts[1],
                indent = parts[2],
                marker = parts[3],
                space = parts[4],
                task = parts[5] + parts[6],
            )
        }
    }
}

internal fun String.columns(): Int = fold(0) { column, c ->
    if (c == '\t') column + TabWidth - column % TabWidth else column + 1
}

private const val TabWidth = 4


internal fun pathPrefix(path: String): String = if (path.isEmpty()) "" else "$path."

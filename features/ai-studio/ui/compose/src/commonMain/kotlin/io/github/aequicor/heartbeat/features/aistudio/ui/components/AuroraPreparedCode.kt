package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeLine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceColorsRoles

internal class AuroraPreparedCode(
    val highlights: List<ReplyCodeLine>?,
    val lines: List<AnnotatedString>,
    val longestLine: Int,
    val compact: List<AnnotatedString>?,
    val colors: WorkspaceColorsRoles = Colors,
)

internal suspend fun prepareAuroraCode(
    source: String,
    highlights: List<ReplyCodeLine>?,
    previous: AuroraPreparedCode?,
    colors: WorkspaceColorsRoles = Colors,
): AuroraPreparedCode {
    val context = currentCoroutineContext()
    var longest = 0
    val lines = if (highlights == null) {
        source.lineSequence().map { line ->
            context.ensureActive()
            longest = maxOf(longest, line.length)
            AnnotatedString(line)
        }.toList()
    } else highlights.mapIndexed { index, line ->
        context.ensureActive()
        longest = maxOf(longest, line.text.length)
        if (previous != null && previous.colors === colors && previous.highlights?.getOrNull(index) === line) {
            return@mapIndexed previous.lines[index]
        }
        buildAnnotatedString {
            append(line.text)
            for (highlight in line.highlights) {
                addStyle(highlight.kind.codeHighlightStyle(colors), highlight.start, highlight.end)
            }
        }
    }
    val compact = if (lines.size <= ShortCodeLineLimit && source.length <= ShortCodeCharacterLimit) {
        lines.chunked(CodeRowsPerItem) { group ->
            if (group.size == 1) group.first() else buildAnnotatedString {
                group.forEachIndexed { position, line ->
                    if (position > 0) append('\n')
                    append(line)
                }
            }
        }
    } else null
    return AuroraPreparedCode(highlights, lines, longest, compact, colors)
}

@Suppress("MagicNumber")
internal val ReplyCodeKind.codeHighlightStyle: SpanStyle
    get() = codeHighlightStyle(Colors)

internal fun ReplyCodeKind.codeHighlightStyle(colors: WorkspaceColorsRoles): SpanStyle = when (this) {
        ReplyCodeKind.Keyword -> SpanStyle(color = colors.SyntaxKeyword)
        ReplyCodeKind.String -> SpanStyle(color = colors.SyntaxString)
        ReplyCodeKind.Comment -> SpanStyle(color = colors.SyntaxComment)
        ReplyCodeKind.Number -> SpanStyle(color = colors.SyntaxNumber)
        ReplyCodeKind.DiffAdd -> SpanStyle(color = colors.DiffAddedInk, background = colors.DiffAddedSurface)
        ReplyCodeKind.DiffDelete -> SpanStyle(color = colors.DiffDeletedInk, background = colors.DiffDeletedSurface)
    }

private const val ShortCodeLineLimit = 32
private const val ShortCodeCharacterLimit = 16_384
internal const val CodeRowsPerItem = 6

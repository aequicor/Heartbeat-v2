package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Mode
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val GutterTint = 0.09f
private const val MinimumDigits = 3

@Composable
internal fun DiffHint(hint: String) {
    val authoringInk = Tokens.current
    DisableSelection {
        SkillText(hint, Modifier.fillMaxWidth().padding(Layout.ContentInset), color = authoringInk.HeaderMuted,
            size = 13)
    }
}

@Composable
internal fun DiffRow(file: DiffFile, row: DiffFile.Row, mode: Mode, onToggle: () -> Unit) {
    when (row) {
        is DiffFile.Line -> CodeLine(row, mode, file.digits, file.highlights[row.key].orEmpty())
        is DiffFile.Hunk -> DisableSelection { DiffHunk(row.range) }
        is DiffFile.Gap -> DisableSelection {
            DiffFoldButton(row, onToggle)
        }
    }
}

@Composable
private fun CodeLine(line: Line, mode: Mode, digits: Int, highlights: List<IntRange>) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val kind = if (mode == Mode.Unified) line.kind else ' '
    val background = lineBackground(kind)
    val color = lineInk(kind)
    val style = HbTypography.Code.copy(
        color = authoringInk.MatrixInk, fontSize = Tokens.CodeSize, lineHeight = Tokens.CodeLineHeight,
    )
    val ranges = if (mode == Mode.Unified) highlights else listOf()
    val highlight = inlineBackground(kind)
    val text = remember(line.key, line.text, ranges, kind, highlight) {
        if (ranges.isEmpty()) {
            AnnotatedString(line.text)
        } else {
            buildAnnotatedString {
                append(line.text)
                ranges.forEach { range ->
                    val start = range.first.coerceIn(0, line.text.length)
                    val end = (range.last + 1).coerceIn(start, line.text.length)
                    if (end > start) addStyle(SpanStyle(background = highlight), start, end)
                }
            }
        }
    }
    val numberWidth = with(LocalDensity.current) {
        val extra = (digits - MinimumDigits).coerceAtLeast(0)
        (Tokens.DiffLineNumber + Layout.Space * extra) * fontScale
    }
    val strip = if (kind == ' ') workspaceInk.ViewerLineNumbers else color.copy(alpha = GutterTint)
    val gutterWidth = if (mode == Mode.Unified) numberWidth * 2 else numberWidth
    Row(
        Modifier.fillMaxWidth().background(background)
            .drawBehind { drawRect(strip, size = Size(gutterWidth.toPx(), size.height)) }
            .padding(end = Layout.Space).padding(vertical = Layout.Stroke),
    ) {
        DisableSelection { LineGutter(line, mode, kind, numberWidth) }
        Column(Modifier.weight(1f)) {
            AuroraText(text, style = style)
            if (mode == Mode.Unified && line.missingNewline) {
                DisableSelection {
                    AuroraText("\\ Нет перевода строки в конце файла", style = style.copy(color =
                        authoringInk.FieldMuted))
                }
            }
        }
    }
}

@Composable
private fun LineGutter(line: Line, mode: Mode, kind: Char, numberWidth: Dp) {
    val gutter = HbTypography.Code.copy(
        color = lineInk(kind), fontSize = Tokens.CodeSize, lineHeight = Tokens.CodeLineHeight,
        textAlign = TextAlign.End,
    )
    val signWidth = if (mode == Mode.Unified) Tokens.DiffSign else Layout.Space
    Row {
        if (mode != Mode.After) {
            AuroraText(if (kind == '+') "" else line.old.toString(),
                Modifier.width(numberWidth).padding(end = Layout.ControlGap), style = gutter, softWrap = false)
        }
        if (mode != Mode.Before) {
            AuroraText(if (kind == '-') "" else line.new.toString(),
                Modifier.width(numberWidth).padding(end = Layout.ControlGap), style = gutter, softWrap = false)
        }
        AuroraText(kind.toString(), Modifier.width(signWidth), style = gutter.copy(textAlign = TextAlign.Center))
    }
}

@Composable
@ReadOnlyComposable
private fun lineBackground(kind: Char): Color = when (kind) {
    '+' -> Colors.current.DiffAddedSurface
    '-' -> Colors.current.DiffDeletedSurface
    else -> Tokens.current.Canvas
}

@Composable
@ReadOnlyComposable
private fun lineInk(kind: Char): Color = when (kind) {
    '+' -> Colors.current.DiffAddedInk
    '-' -> Colors.current.DiffDeletedInk
    else -> Tokens.current.FieldMuted
}

@Composable
@ReadOnlyComposable
private fun inlineBackground(kind: Char): Color = when (kind) {
    '+' -> Colors.current.DiffAddedHighlight
    '-' -> Colors.current.DiffDeletedHighlight
    else -> Color.Transparent
}

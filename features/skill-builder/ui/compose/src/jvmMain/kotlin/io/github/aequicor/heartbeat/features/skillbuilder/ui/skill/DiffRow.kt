package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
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
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Mode

private const val GutterTint = 0.09f
private const val MinimumDigits = 3

@Composable
internal fun DiffHint(hint: String) {
    DisableSelection {
        SkillText(hint, Modifier.fillMaxWidth().padding(Layout.ContentInset), color = Tokens.HeaderMuted, size = 13)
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
    val kind = if (mode == Mode.Unified) line.kind else ' '
    val background = lineBackground(kind)
    val color = lineInk(kind)
    val style = HbTypography.Code.copy(
        color = Tokens.MatrixInk, fontSize = Tokens.CodeSize, lineHeight = Tokens.CodeLineHeight,
    )
    val ranges = if (mode == Mode.Unified) highlights else emptyList()
    val text = remember(line.key, line.text, ranges, kind) {
        if (ranges.isEmpty()) {
            AnnotatedString(line.text)
        } else {
            val highlight = inlineBackground(kind)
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
    val strip = if (kind == ' ') Colors.ViewerLineNumbers else color.copy(alpha = GutterTint)
    val gutterWidth = if (mode == Mode.Unified) numberWidth * 2 else numberWidth
    Row(
        Modifier.fillMaxWidth().background(background)
            .drawBehind { drawRect(strip, size = Size(gutterWidth.toPx(), size.height)) }
            .padding(end = Layout.Space).padding(vertical = Layout.Stroke),
    ) {
        DisableSelection { LineGutter(line, mode, kind, numberWidth) }
        Column(Modifier.weight(1f)) {
            BasicText(text, style = style)
            if (mode == Mode.Unified && line.missingNewline) {
                DisableSelection {
                    BasicText("\\ Нет перевода строки в конце файла", style = style.copy(color = Tokens.FieldMuted))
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
            BasicText(if (kind == '+') "" else line.old.toString(),
                Modifier.width(numberWidth).padding(end = Layout.ControlGap), style = gutter, softWrap = false)
        }
        if (mode != Mode.Before) {
            BasicText(if (kind == '-') "" else line.new.toString(),
                Modifier.width(numberWidth).padding(end = Layout.ControlGap), style = gutter, softWrap = false)
        }
        BasicText(kind.toString(), Modifier.width(signWidth), style = gutter.copy(textAlign = TextAlign.Center))
    }
}

private fun lineBackground(kind: Char): Color = when (kind) {
    '+' -> Colors.DiffAddedSurface
    '-' -> Colors.DiffDeletedSurface
    else -> Tokens.Canvas
}

private fun lineInk(kind: Char): Color = when (kind) {
    '+' -> Colors.DiffAddedInk
    '-' -> Colors.DiffDeletedInk
    else -> Tokens.FieldMuted
}

private fun inlineBackground(kind: Char): Color = when (kind) {
    '+' -> Colors.DiffAddedHighlight
    '-' -> Colors.DiffDeletedHighlight
    else -> Color.Transparent
}

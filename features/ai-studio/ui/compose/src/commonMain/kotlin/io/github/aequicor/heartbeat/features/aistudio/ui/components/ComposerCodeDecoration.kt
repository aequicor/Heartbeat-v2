@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceColorsRoles
import ru.aequicor.uikit.workspace.WorkspaceLayout

@Composable
internal fun Modifier.composerCodeSurfaces(
    layoutProvider: () -> TextLayoutResult?,
    surfaces: List<ComposerCodeSurface>,
    lines: List<ComposerCodeLine>,
    geometry: ComposerMarkdownGeometry,
    numberStyle: TextStyle,
    scrollProvider: () -> Float,
): Modifier {
    val colors = WorkspaceColors.current
    return drawBehind {
    val layout = layoutProvider() ?: return@drawBehind
    val scroll = scrollProvider()
    val first = layout.getLineForVerticalPosition(scroll)
    val last = layout.getLineForVerticalPosition(scroll + size.height)
    val gap = WorkspaceLayout.SmallGap.toPx()
    clipRect {
        for (surface in surfaces) {
            val header = layout.getLineForOffset(surface.range.start)
            val closing = if (surface.hasClosing) layout.getLineForOffset(surface.range.end) else layout.lineCount
            if (header > last) break
            if (closing < first) continue
            val body = layout.getLineForOffset(surface.bodyStart)
            drawCodeCard(layout, surface, geometry, header, body, closing, scroll, colors)
            drawFolds(layout, maxOf(body, first)..minOf(closing - 1, last), scroll, colors.MessageMuted)
        }
        for (line in lines) {
            val index = layout.getLineForOffset(line.offset)
            if (index < first) continue
            if (index > last) break
            val measured = geometry.measurer.measure(line.number.toString(), numberStyle)
            drawText(
                measured,
                topLeft = Offset(
                    layout.getLineLeft(index) - gap - measured.multiParagraph.maxIntrinsicWidth,
                    layout.getLineTop(index) - scroll,
                ),
            )
        }
    }
}

}

private fun DrawScope.drawFolds(layout: TextLayoutResult, rows: IntRange, scroll: Float, color: Color) {
    for (line in rows) {
        val end = layout.getLineEnd(line)
        if (end <= layout.getLineStart(line) || endsOnLineBreak(layout.layoutInput.text, end)) continue
        val box = layout.getBoundingBox(end - 1)
        // A wrap at the field edge has no reserved trailing cell. Use the folded
        // space, or the empty number column of the continuation for an unbroken token.
        val marker = when {
            box.right + box.width <= size.width -> box.right
            layout.layoutInput.text[end - 1].isWhitespace() && box.left + box.width <= size.width -> box.left
            else -> null
        }
        val row = if (marker == null) line + 1 else line
        val x = marker ?: (layout.getLineLeft(row) - WorkspaceLayout.SmallGap.toPx() - box.width)
        drawCodeFoldMarker(
            x, layout.getLineTop(row) - scroll, layout.getLineBottom(row) - scroll,
            box.width, color,
        )
    }
}

private fun DrawScope.drawCodeCard(
    layout: TextLayoutResult,
    surface: ComposerCodeSurface,
    geometry: ComposerMarkdownGeometry,
    header: Int,
    body: Int,
    closing: Int,
    scroll: Float,
    colors: WorkspaceColorsRoles,
) {
    val inset = WorkspaceLayout.ContentInset.toPx()
    val radius = CornerRadius(WorkspaceLayout.SmallRadius.toPx())
    val stroke = WorkspaceLayout.Stroke.toPx().roundToInt().coerceAtLeast(1).toFloat()
    val band = geometry.band.toPx()
    val bodyTop = layout.getLineTop(body) - scroll
    val bodyBottom = if (closing > body) layout.getLineBottom(closing - 1) - scroll else bodyTop
    // Anchor the header to the actual code grid, including when the editable info string wraps.
    val rule = bodyTop - WorkspaceLayout.Space.toPx() - stroke
    val top = when {
        !surface.hasHeader -> bodyTop
        body > header + 1 -> layout.getLineTop(header) - scroll
        else -> rule - band
    }
    val bottom = when {
        !surface.hasClosing -> bodyBottom
        surface.editing -> layout.getLineBottom(closing) - scroll
        else -> bodyBottom + inset
    }
    drawRoundRect(colors.WorkHover, Offset(0f, top), Size(size.width, bottom - top), radius)
    if (surface.hasHeader && body > header) {
        drawRect(colors.WorkDivider, Offset(0f, rule), Size(size.width, stroke))
        val label = surface.label
        if (label != null) {
            val measured = geometry.measurer.measure(
                label, geometry.labelStyle, overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = Constraints(maxWidth = (size.width - 2 * inset).toInt().coerceAtLeast(0)),
            )
            drawText(measured, topLeft = Offset(inset, top + (band - measured.size.height) / 2f))
        }
    }
    if (body < closing) {
        val gap = WorkspaceLayout.SmallGap.toPx()
        val edge = (layout.getLineLeft(body) - gap / 2f - stroke / 2f).roundToInt().toFloat()
        drawRect(colors.WorkDivider, Offset(edge, bodyTop), Size(stroke, bodyBottom - bodyTop))
    }
}

private fun endsOnLineBreak(text: AnnotatedString, lineEnd: Int): Boolean =
    lineEnd == text.length || text.paragraphStyles.any { it.end == lineEnd } ||
        (lineEnd in 1..text.length && text[lineEnd - 1] == '\n') ||
        (lineEnd < text.length && text[lineEnd] == '\n')

/** Downward hook placed where a code line folds, leaving the folded space visible as a gap. */
internal fun DrawScope.drawCodeFoldMarker(
    fold: Float,
    top: Float,
    bottom: Float,
    unit: Float,
    color: Color,
) {
    val height = bottom - top
    val stroke = (height * .06f).coerceAtLeast(1f)
    val shaft = top + height * .34f
    val tip = top + height * .7f
    val corner = fold + unit * .45f
    drawLine(color, Offset(fold + unit * .05f, shaft), Offset(corner, shaft), stroke, StrokeCap.Round)
    drawLine(color, Offset(corner, shaft), Offset(corner, tip), stroke, StrokeCap.Round)
    drawLine(color, Offset(corner - unit * .18f, tip - unit * .18f), Offset(corner, tip), stroke, StrokeCap.Round)
    drawLine(color, Offset(corner + unit * .18f, tip - unit * .18f), Offset(corner, tip), stroke, StrokeCap.Round)
}

@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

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
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import kotlin.math.roundToInt

/** Fence rhythm and chrome, sized from the same tokens as a code block in a message. */
internal class ComposerCodeGeometry(
    val header: ParagraphStyle,
    val line: ParagraphStyle,
    val band: Dp,
    val labelStyle: TextStyle,
    val measurer: TextMeasurer,
)

internal fun Modifier.composerCodeSurfaces(
    layoutProvider: () -> TextLayoutResult?,
    surfaces: List<ComposerCodeSurface>,
    gutter: Dp,
    inset: Dp,
    geometry: ComposerCodeGeometry,
    scrollProvider: () -> Float,
): Modifier = drawBehind {
    val layout = layoutProvider() ?: return@drawBehind
    val scroll = scrollProvider()
    val firstOffset = layout.getLineStart(layout.getLineForVerticalPosition(scroll))
    val lastOffset = layout.getLineEnd(layout.getLineForVerticalPosition(scroll + size.height))
    val firstRange = surfaces.binarySearch { surface -> if (surface.range.end < firstOffset) -1 else 1 }.inv()
    val left = -(gutter.toPx() + inset.toPx())
    val width = size.width - left + inset.toPx()
    val radius = CornerRadius(HbAuroraLayout.SmallRadius.toPx())
    val stroke = HbAuroraLayout.Stroke.toPx().roundToInt().coerceAtLeast(1).toFloat()
    val band = geometry.band.toPx()
    clipRect(left = left, top = 0f, right = size.width + inset.toPx(), bottom = size.height) {
        for (index in firstRange until surfaces.size) {
            val surface = surfaces[index]
            val range = surface.range
            if (range.start >= lastOffset) break
            val headerLine = layout.getLineForOffset(range.start)
            val lastChar = range.end - 1
            // A retained trailing newline starts an intentional empty code line, even at EOF.
            val lastOffset = if (layout.layoutInput.text[lastChar] == '\n') range.end else lastChar
            val lastLine = layout.getLineForOffset(lastOffset)
            val top = layout.getLineTop(headerLine) - scroll
            val bottom = layout.getLineBottom(lastLine) - scroll
            if (bottom > 0f && top < size.height) {
                drawRoundRect(HbAuroraColors.WorkHover, Offset(left, top), Size(width, bottom - top), radius)
                if (lastLine > headerLine) {
                    val rule = top + band
                    drawRect(HbAuroraColors.WorkDivider, Offset(left, rule), Size(width, stroke))
                    surface.label?.let { label ->
                        val measured = geometry.measurer.measure(label, geometry.labelStyle)
                        drawText(
                            measured,
                            topLeft = Offset(-gutter.toPx(), rule - band + (band - measured.size.height) / 2f),
                        )
                    }
                }
            }
        }
    }
}

internal fun Modifier.composerCodeGutter(
    layoutProvider: () -> TextLayoutResult?,
    surfaces: List<ComposerCodeSurface>,
    lines: List<ComposerCodeLine>,
    measurer: TextMeasurer,
    numberStyle: TextStyle,
    gutter: Dp,
    scrollProvider: () -> Float,
    divider: Color,
    marker: Color,
): Modifier = drawBehind {
    val layout = layoutProvider() ?: return@drawBehind
    if (gutter <= 0.dp) return@drawBehind
    val text = layout.layoutInput.text
    val scroll = scrollProvider()
    val inset = HbAuroraLayout.SmallGap.toPx()
    val stroke = HbAuroraLayout.Stroke.toPx().roundToInt().coerceAtLeast(1).toFloat()
    clipRect(left = -gutter.toPx(), top = 0f, right = size.width, bottom = size.height) {
        for (line in lines) {
            val index = layout.getLineForOffset(line.offset)
            val top = layout.getLineTop(index) - scroll
            val bottom = layout.getLineBottom(index) - scroll
            if (bottom <= 0f || top >= size.height) continue
            val measured = measurer.measure(line.number.toString(), numberStyle)
            drawText(
                measured,
                topLeft = Offset(
                    -inset - measured.size.width,
                    top + (bottom - top - measured.size.height) / 2f,
                ),
            )
        }
        val edge = (-inset / 2f - stroke / 2f).roundToInt().toFloat()
        val firstOffset = layout.getLineStart(layout.getLineForVerticalPosition(scroll))
        val visibleEnd = layout.getLineEnd(layout.getLineForVerticalPosition(scroll + size.height))
        val firstRange = surfaces.binarySearch { surface -> if (surface.range.end < firstOffset) -1 else 1 }.inv()
        for (index in firstRange until surfaces.size) {
            val range = surfaces[index].range
            if (range.start >= visibleEnd) break
            val lastChar = range.end - 1
            if (lastChar < 0 || lastChar >= text.length) continue
            val rangeEnd = if (text[lastChar] == '\n') range.end else lastChar
            val top = layout.getLineTop(layout.getLineForOffset(range.start)) - scroll
            val lastLine = layout.getLineForOffset(rangeEnd)
            val bottom = layout.getLineBottom(lastLine) - scroll
            if (bottom > 0f && top < size.height) {
                drawRect(divider, Offset(edge, top), Size(stroke, bottom - top))
            }
            for (line in layout.getLineForOffset(range.start) until lastLine) {
                val end = layout.getLineEnd(line)
                val last = end - 1
                if (last <= layout.getLineStart(line) || last < range.start) continue
                if (endsOnLineBreak(text, end)) continue
                drawCodeFoldMarker(
                    layout.getBoundingBox(last).right,
                    layout.getLineTop(line) - scroll,
                    layout.getLineBottom(line) - scroll,
                    layout.getBoundingBox(last).width,
                    marker,
                )
            }
        }
    }
}

private fun endsOnLineBreak(text: AnnotatedString, lineEnd: Int): Boolean =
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

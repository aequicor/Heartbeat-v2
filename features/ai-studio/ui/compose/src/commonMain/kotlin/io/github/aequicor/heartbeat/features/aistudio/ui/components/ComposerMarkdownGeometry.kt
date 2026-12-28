package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import kotlin.math.roundToInt

/** Reserve the same marker columns and code header as the corresponding message blocks. */
internal class ComposerMarkdownGeometry(
    private val style: TextStyle,
    val labelStyle: TextStyle,
    val codeStyle: TextStyle,
    val measurer: TextMeasurer,
    private val density: Density,
    private val touch: Boolean,
) {
    private val digit = measurer.measure("0", codeStyle)
    private val digitWidth = digit.size.width
    val codeCellWidth = digit.getBoundingBox(0).width
    val spaceWidth by lazy { measurer.measure(" ", style).getBoundingBox(0).width }
    val band = if (touch) Layout.FileViewerHeader else Layout.FilePaneHeader
    private val header = with(density) {
        val height = band + Layout.Stroke + Layout.Space
        // The space below the rule belongs to the body. Centre editable syntax in the band.
        val extra = (band.toPx() - labelStyle.fontSize.toPx()).coerceAtLeast(0f)
        val leading = extra / 2f / (extra + (height - band).toPx())
        labelStyle.toParagraphStyle().copy(
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment(leading), LineHeightStyle.Trim.None),
            lineHeight = height.toSp(),
            textIndent = TextIndent(Layout.ContentInset.toSp(), Layout.ContentInset.toSp()),
        )
    }

    private val labelMetrics by lazy { measurer.measure("M", labelStyle) }

    // Both caret and selection follow the label, excluding the rule and body padding.
    fun headerCaret(layout: TextLayoutResult, offset: Int): Rect {
        val baseline = layout.getLineBaseline(layout.getLineForOffset(offset))
        val top = (baseline - labelMetrics.firstBaseline).roundToInt().toFloat()
        return layout.getCursorRect(offset).copy(top = top, bottom = top + labelMetrics.size.height)
    }

    // A separator can extend the native line box by the gap to the next block.
    // Measure the text grid independently, keeping a heading's own line height.
    fun textCaret(layout: TextLayoutResult, offset: Int): Rect {
        val line = layout.getLineForOffset(offset)
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line)
        val caret = layout.getCursorRect(offset)
        val text = layout.layoutInput.text
        val gap = text.spanStyles.any { it.item.baselineShift != null && it.start in start..end }
        if (!gap) return caret
        val paragraph = text.paragraphStyles.firstOrNull { start >= it.start && start < it.end }
        val height = paragraph?.item?.lineHeight?.takeUnless { it == TextUnit.Unspecified } ?: style.lineHeight
        val top = layout.getLineTop(line).coerceAtLeast(0f)
        return caret.copy(top = top, bottom = top + with(density) { height.toPx() })
    }

    fun cursorBrush(layout: TextLayoutResult, offset: Int, header: Boolean, color: Color): Brush {
        val caret = if (header) headerCaret(layout, offset) else textCaret(layout, offset)
        return Brush.verticalGradient(
            0f to Color.Transparent, 0f to color, 1f to color, 1f to Color.Transparent,
            startY = caret.top, endY = caret.bottom,
        )
    }

    // A paragraph embedded in a proportional field can round the two fonts' leading
    // separately. Measure that extra leading once, before applying the local indent.
    private val codeParagraph by lazy {
        val paragraph = codeStyle.toParagraphStyle()
        val sample = buildAnnotatedString {
            append("0\n0")
            addStyle(codeStyle.toSpanStyle(), 0, length)
            addStyle(paragraph, 0, length)
        }
        val embedded = measurer.measure(sample, style).size.height
        val message = measurer.measure(sample.text, codeStyle).size.height
        val extra = (embedded - message).coerceAtLeast(0)
        with(density) {
            paragraph.copy(lineHeight = (codeStyle.lineHeight.toPx() - extra / 4f).toSp())
        }
    }

    fun codeParagraphs(
        opening: Int,
        body: Int,
        end: Int,
        lines: Int,
        out: MutableList<MarkdownDecoration>,
    ) {
        out += MarkdownDecoration(
            construct = opening until opening,
            text = "",
            style = labelStyle.toSpanStyle(),
            styleRange = opening until body,
            paragraph = header,
        )
        if (body < end) {
            out += MarkdownDecoration(
                construct = body until body,
                text = "",
                style = codeStyle.toSpanStyle(),
                styleRange = body until end,
                paragraph = indentedCode(lines),
            )
        }
    }

    // At EOF an empty code line has no glyph to carry its local indent. This run is
    // output-only and vanishes on the first keystroke, without a source cursor stop.
    fun emptyCodeLine(offset: Int, number: Int) = MarkdownDecoration(
        construct = offset until offset,
        text = "\u200B",
        style = codeStyle.toSpanStyle(),
        paragraph = indentedCode(number),
        lineNumber = number,
    )

    private fun indentedCode(lines: Int): ParagraphStyle = with(density) {
        val start = (Layout.ContentInset + codeNumberColumn(lines, digitWidth)).toSp()
        codeParagraph.copy(textIndent = TextIndent(start, start))
    }

    private val ascent by lazy {
        measurer.measure("M", style.copy(lineHeight = TextUnit.Unspecified)).firstBaseline.coerceAtLeast(1f)
    }

    fun bottomGap(gap: Dp) = SpanStyle(baselineShift = BaselineShift(-with(density) { gap.toPx() } / ascent))

    fun heading(level: Int): ParagraphStyle {
        val size = auroraHeadingSize(level, style.fontSize.value, touch)
        return ParagraphStyle(lineHeight = size.lineHeight.sp)
    }

    fun hangingIndent(width: Dp, listInset: Dp? = null) = with(density) {
        ParagraphStyle(
            lineHeight = if (listInset == null) TextUnit.Unspecified else style.listLineHeight,
            textIndent = TextIndent((listInset ?: Dp.Hairline).toSp(), width.toSp()),
        )
    }

    fun listColumn(labels: List<String>): Dp = measurer.listColumn(labels, style, density)

    fun markerGap(label: String, width: Dp): SpanStyle {
        val measured = measurer.measure("$label ", style).getCursorRect(label.length + 1).left
        return SpanStyle(letterSpacing = with(density) { (width.toPx() - measured).toSp() })
    }
}

internal fun Density.codeNumberColumn(lines: Int, digitWidth: Int): Dp =
    (lines.toString().length * digitWidth).toDp() + Layout.SmallGap

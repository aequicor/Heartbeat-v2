package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil
import kotlin.math.roundToInt
import ru.aequicor.uikit.components.AuroraText as KitText

private val LocalTimestampParagraph = staticCompositionLocalOf<MessageTextGeometry?> { null }

internal fun timestampParagraph(value: MessageTextGeometry) = LocalTimestampParagraph provides value

private val TimestampTailBaseline = HorizontalAlignmentLine(::maxOf)

private val TimestampTailTop = HorizontalAlignmentLine(::maxOf)

private val TimestampTailRight = VerticalAlignmentLine(::maxOf)

@Composable
internal fun AuroraTimestampParagraph(
    text: AnnotatedString,
    modifier: Modifier,
    style: TextStyle,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val geometry = remember { MessageTextGeometry() }
    val messageParagraph = LocalTimestampParagraph.current
    val reflow = LocalAuroraPromotedReplyHeights.current?.takeIf { it.previousParagraph != null }
    val measurer = if (reflow == null) null else rememberTextMeasurer()
    DisposableEffect(messageParagraph, geometry) {
        onDispose { messageParagraph?.clear(geometry.layout) }
    }
    val reportTail = Modifier.layout { measurable, constraints ->
        val paragraph = measurable.measure(constraints)
        val tail = geometry.layout?.let { it.timestampTail(it.lastBaseline.roundToInt()) }
        // Record the text coordinates so the footer sees the paragraph's position within the document.
        val lines = if (tail == null) emptyMap() else mapOf(
            TimestampTailBaseline to tail.baseline,
            TimestampTailTop to tail.top,
            TimestampTailRight to tail.right,
        )
        val height = if (reflow != null && measurer != null && constraints.hasBoundedWidth) {
            // Measure the settled footer position independently of the word wraps shown during the slide.
            val targetWidth = constraints.maxWidth + reflow.horizontalOffset
            val target = measurer.measure(text, style, constraints = Constraints(maxWidth = targetWidth))
            reflow.finalParagraph = target
            reflow.paragraphHeight(target.size.height, paragraph.height)
        } else paragraph.height
        layout(paragraph.width, height, alignmentLines = lines) {
            paragraph.place(0, 0)
        }
    }
    AuroraReplyText(text, modifier.then(reportTail), style, onTextLayout = { layout ->
        messageParagraph?.update(layout)
        geometry.update(layout)
        onTextLayout(layout)
    })
}

internal class MessageTextGeometry {
    // Read during the parent's measure pass, after KitText reports its layout.
    var layout: TextLayoutResult? = null
        private set
    private var occupied: Int? = null

    fun update(result: TextLayoutResult) {
        if (layout === result) return
        layout = result
        occupied = null
    }

    fun clear(result: TextLayoutResult?) {
        if (layout === result) {
            layout = null
            occupied = null
        }
    }

    fun occupiedWidth(): Int = occupied ?: checkNotNull(layout).occupiedWidth().also { occupied = it }
}

internal fun TextLayoutResult.occupiedWidth(): Int = ceil((0 until lineCount).maxOfOrNull(::getLineRight) ?: 0f).toInt()

internal class TimestampTail(val baseline: Int, val top: Int, val right: Int) {

    fun stampTop(stamp: Placeable, stampX: Int, gap: Int, bodyHeight: Int): Int? {
        val stampBaseline = stamp[FirstBaseline]
        if (stampBaseline == AlignmentLine.Unspecified || stampBaseline != stamp[LastBaseline]) return null

        val stampTop = baseline - stampBaseline
        return stampTop.takeIf { right + gap <= stampX && it >= top && it + stamp.height <= bodyHeight }
    }
}

internal fun Placeable.timestampTail(): TimestampTail? {
    val right = this[TimestampTailRight]
    if (right <= 0) return null
    return TimestampTail(this[TimestampTailBaseline], this[TimestampTailTop], right)
}

internal fun TextLayoutResult.timestampTail(baseline: Int): TimestampTail? {
    val line = lineCount - 1
    if (line < 0 || baseline == AlignmentLine.Unspecified || !hasLeftToRightTail(line)) return null

    val top = baseline - (getLineBaseline(line) - getLineTop(line)).roundToInt()
    return TimestampTail(baseline, top, ceil(getLineRight(line)).toInt())
}

private fun TextLayoutResult.hasLeftToRightTail(line: Int): Boolean {
    val start = getLineStart(line)
    val end = getLineEnd(line, visibleEnd = true)
    return end > start && !layoutInput.text.endsWith('\n') &&
        getParagraphDirection(start) == ResolvedTextDirection.Ltr &&
        (start until end).all { getBidiRunDirection(it) == ResolvedTextDirection.Ltr }
}

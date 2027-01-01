@file:JvmName("LegacyAuroraMessageTimestampKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.ceil
import kotlin.math.roundToInt
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val LocalAuroraExternalTimestamp = staticCompositionLocalOf<MutableState<Boolean>?> { null }

private data class FooterCorrection(val estimated: Int, val actual: Int)

private val AttachmentInfoStart = VerticalAlignmentLine(::minOf)

private val AttachmentInfoEnd = VerticalAlignmentLine(::maxOf)

private val AttachmentInfoBottom = HorizontalAlignmentLine(::maxOf)

@Composable
internal fun AuroraMessageTimestamp(
    time: String,
    inlineAllowed: Boolean,
    textSetsWidth: Boolean,
    modifier: Modifier = Modifier,
    bottomPadding: Dp? = null,
    footerTransition: AuroraReplyPromotion.Heights? = null,
    status: @Composable () -> Unit = {},
    content: @Composable ((TextLayoutResult) -> Unit) -> Unit,
) {
    val text = remember { MessageTextGeometry() }
    val paragraph = remember { MessageTextGeometry() }
    val correction = remember { mutableStateOf<FooterCorrection?>(null) }
    val externalTimestamp = LocalAuroraExternalTimestamp.current
    if (externalTimestamp != null) {
        DisposableEffect(externalTimestamp) {
            onDispose { externalTimestamp.value = false }
        }
    }
    Layout(
        contents = listOf(
            { CompositionLocalProvider(timestampParagraph(paragraph)) { Box { content(text::update) } } },
            status,
            { if (time.isNotBlank()) AuroraTimestampText(time) },
        ),
        modifier = modifier,
    ) { (contentSlot, statusSlot, timeSlot), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val body = contentSlot.single().measure(loose)
        val delivery = statusSlot.singleOrNull()?.measure(loose)
        val textLayout = text.layout
        val bodyWidth = if (textSetsWidth && textLayout != null) text.occupiedWidth() else body.width
        val stamp = timeSlot.singleOrNull()?.measure(loose)
        val footerWidth = if (delivery != null && stamp != null) {
            delivery.width + AuroraLayout.Space.roundToPx() + stamp.width
        } else delivery?.width ?: 0
        val width = constraints.constrainWidth(maxOf(bodyWidth, footerWidth))
        val finalParagraph = footerTransition?.finalParagraph
        val targetWidth = finalParagraph?.occupiedWidth()?.let { maxOf(it, footerWidth) } ?: width
        val fittingStamp = stamp?.takeIf { it.width <= width }
        externalTimestamp?.value = stamp != null && fittingStamp == null
        placeMessageContent(
            width, targetWidth, body, delivery, fittingStamp, inlineAllowed, textLayout.takeIf { textSetsWidth },
            bottomPadding?.roundToPx(), finalParagraph ?: paragraph.layout, correction, footerTransition,
        )
    }
}

private fun MeasureScope.placeMessageContent(
    width: Int,
    targetWidth: Int,
    body: Placeable,
    delivery: Placeable?,
    stamp: Placeable?,
    inlineAllowed: Boolean,
    inlineText: TextLayoutResult?,
    bottomPadding: Int?,
    paragraph: TextLayoutResult?,
    correction: MutableState<FooterCorrection?>,
    footerTransition: AuroraReplyPromotion.Heights?,
): MeasureResult {
    val gap = AuroraLayout.Space.roundToPx()
    val rowGap = AuroraLayout.SmallGap.roundToPx()
    val stampX = width - (stamp?.width ?: 0)
    val targetStampX = targetWidth - (stamp?.width ?: 0)
    val previousParagraph = footerTransition?.previousParagraph
    val targetBodyHeight = if (previousParagraph != null && paragraph != null) paragraph.size.height else body.height
    // Inherited alignment lines can traverse the entire message, including nested lazy layouts.
    // Read the body's lines after placement to avoid Compose issue 549552303.
    // The final paragraph usually ends at the bottom of the body. Its measured text can
    // reserve the correct height on the first frame, before inherited offsets are available.
    val inlineGap = ceil(AuroraLayout.Space.toPx()).toInt()
    val estimatedInline = if (inlineAllowed && paragraph != null && stamp != null && delivery == null) {
        val baseline = targetBodyHeight - paragraph.size.height + paragraph.lastBaseline.roundToInt()
        paragraph.timestampTail(baseline)?.stampTop(stamp, targetStampX, inlineGap, targetBodyHeight) != null
    } else false
    val estimated = when {
        estimatedInline || stamp == null && delivery == null -> bottomPadding ?: gap
        else -> (bottomPadding ?: rowGap) + rowGap + maxOf(stamp?.height ?: 0, delivery?.height ?: 0)
    }
    val fullFooter = correction.value?.takeIf { it.estimated == estimated }?.actual ?: estimated
    val footer = footerTransition?.footerHeight(body.height, fullFooter) ?: fullFooter
    return layout(width, body.height + footer) {
        body.place(0, 0)
        val stampInline = if (stamp != null && inlineAllowed && previousParagraph != null && paragraph != null) {
            paragraph.timestampTail(paragraph.lastBaseline.roundToInt())
                ?.stampTop(stamp, targetStampX, inlineGap, targetBodyHeight)
        } else if (stamp != null && inlineAllowed) {
            val tail = body.timestampTail() ?: inlineText?.timestampTail(body[LastBaseline])
            if (tail != null) tail.stampTop(stamp, stampX, inlineGap, body.height)
            else body.attachmentStampTop(stamp, stampX, inlineGap, rowGap)
        } else {
            null
        }
        val footerY = targetBodyHeight + rowGap
        val splitFooter = delivery != null && delivery.width + gap > stampX
        val baselineShift = if (!splitFooter && stampInline == null && delivery != null && stamp != null) {
            val statusBaseline = delivery[FirstBaseline]
            val stampBaseline = stamp[FirstBaseline]
            if (statusBaseline == AlignmentLine.Unspecified || stampBaseline == AlignmentLine.Unspecified) 0
            else statusBaseline - stampBaseline
        } else 0
        val statusY = footerY + maxOf(0, -baselineShift)
        val stampY = stampInline ?: if (splitFooter) {
            statusY + delivery.height + rowGap
        } else {
            footerY + maxOf(0, baselineShift)
        }
        val footerBottom = maxOf(stamp?.let { stampY + it.height } ?: 0, delivery?.let { statusY + it.height } ?: 0)
        val bottom = bottomPadding ?: if (stampInline != null || footerBottom == 0) gap else rowGap
        val actual = maxOf(0, footerBottom - targetBodyHeight) + bottom
        correction.value = if (actual == estimated) null else FooterCorrection(estimated, actual)
        delivery?.place(0, statusY)
        if (footerTransition == null) stamp?.place(stampX, stampY)
        else if (stamp != null) {
            // Let a separate timestamp move into the available footer as it fades in.
            val availableY = body.height + footer - stamp.height
            val visibleY = if (previousParagraph != null) {
                val firstX = footerTransition.paragraphStartWidth() - stamp.width
                val firstY = previousParagraph.timestampTail(previousParagraph.lastBaseline.roundToInt())
                    ?.stampTop(stamp, firstX, inlineGap, previousParagraph.size.height)
                    ?: (previousParagraph.size.height + rowGap)
                minOf(footerTransition.interpolate(firstY, stampY), availableY)
            } else minOf(stampY, availableY)
            val covered = if (stampInline == null && previousParagraph == null) {
                (body.height - visibleY).coerceAtLeast(0)
            } else 0
            stamp.placeWithLayer(stampX, visibleY) {
                alpha = footerTransition.timestampOpacity
                if (covered > 0) {
                    // The line box can overlap the last paragraph while the footer is opening.
                    shape = GenericShape { size, _ ->
                        addRect(Rect(0f, covered.toFloat().coerceAtMost(size.height), size.width, size.height))
                    }
                    clip = true
                }
            }
        }
    }
}

internal fun Modifier.attachmentTimestampTail(): Modifier = layout { measurable, constraints ->
    val info = measurable.measure(constraints)
    val lines = mapOf(
        AttachmentInfoStart to 0,
        AttachmentInfoEnd to info.width,
        AttachmentInfoBottom to info.height,
    )
    layout(info.width, info.height, alignmentLines = lines) { info.place(0, 0) }
}

private fun Placeable.attachmentStampTop(stamp: Placeable, stampX: Int, gap: Int, rowGap: Int): Int? {
    val start = this[AttachmentInfoStart]
    if (start == AlignmentLine.Unspecified || stampX < start) return null
    val top = height - stamp.height
    val clearsInfo = top >= this[AttachmentInfoBottom] + rowGap || stampX >= this[AttachmentInfoEnd] + gap
    return top.takeIf { it >= 0 && clearsInfo }
}

@Composable
internal fun AuroraTimestampText(time: String, modifier: Modifier = Modifier) {
    KitText(
        time, modifier,
        softWrap = false,
        maxLines = 1,
        style = auroraTimestampStyle(),
    )
}

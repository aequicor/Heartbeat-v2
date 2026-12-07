package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Anchor
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Message
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal val LocalAuroraHistoryReflow = compositionLocalOf<AuroraHistoryReflow?> { null }

/** Anchors the activated row while a work disclosure changes the size of its reply. */
internal class AuroraHistoryReflow(
    private val list: LazyListState,
    val tail: AuroraTailFollow = AuroraTailFollow(list),
    restoredAnchor: Anchor? = null,
    private val incomingReplyId: String? = null,
    private val committedReplyId: () -> String? = { null },
    private val currentViewportHeight: () -> Dp = { Dp.Hairline },
) : NestedScrollConnection {
    val viewportHeight: Dp get() = currentViewportHeight()
    private var reservedTail by mutableFloatStateOf(0f)
    private var anchored: AnchoredResize? = null
    private var visualAnchor by mutableStateOf<VisualWorkAnchor?>(null)
    private var streamingStage: StreamingStageResize? = null
    private var workBatchReplyId: String? = null
    private val preCompensated = mutableSetOf<String>()
    private val htmlCompensated = mutableSetOf<String>()
    private var openingAnchor = restoredAnchor?.takeIf { it.offset > 0 && it.messageId != null }
    private var incomingAnswerPlaced by mutableStateOf(false)
    private val shortHistoryClearances = mutableStateMapOf<String, State<Int>>()

    init {
        // A jump back to the tail must not leave dead reserved space below the newest reply.
        tail.onReturnToTail = { reservedTail = 0f }
    }

    // A top-aligned list that fits its viewport has no scroll offset to absorb the new clearance.
    val shortHistoryTopShift: Int get() = shortHistoryClearances.values.sumOf { it.value }

    fun openingOffset(id: String): Int = openingAnchor?.takeIf { it.messageId == id }?.offset ?: 0

    fun isIncomingReply(id: String): Boolean = id == incomingReplyId

    fun commitsReplyHeight(id: String): Boolean = id == committedReplyId()

    fun isPreparingIncomingAnswer(id: String): Boolean = isIncomingReply(id) && !incomingAnswerPlaced

    fun finishOpening(id: String) {
        if (isIncomingReply(id)) incomingAnswerPlaced = true
        if (openingAnchor?.messageId == id) openingAnchor = null
    }

    fun beforeToggle(
        id: String, historyHeight: Int, answerHeight: Int, clearance: State<Int>?, scope: CoroutineScope,
        keepVisualTop: Boolean = false,
    ) {
        tail.releaseReplyStart(id)
        val shortHistory = !list.canScrollForward && !list.canScrollBackward
        if (clearance != null && (shortHistory || id in shortHistoryClearances)) {
            shortHistoryClearances[id] = clearance
        }
        // A previous animation frame may already have requested a scroll offset that has not
        // been measured. Keep the original geometry and pending corrections on a reversal.
        val anchor = anchorFor(id) ?: run {
            val streaming = streamingStageFor(id)
            streamingStage = null
            val toTail = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
                ?.let { (-it.offset).coerceAtLeast(0) } ?: historyHeight
            val anchorKey = list.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == list.firstVisibleItemIndex }?.key
            AnchoredResize(
                id, historyHeight, answerHeight, reservedTail, list.firstVisibleItemIndex, anchorKey,
                streaming?.before?.offset ?: list.firstVisibleItemScrollOffset, toTail, tail.inputGeneration,
            ).apply {
                if (streaming != null) {
                    stageDelta = streaming.delta
                    appliedOffset = offset + stageDelta
                }
            }
        }
        anchored = anchor
        if (visualAnchor?.owner !== anchor) {
            visualAnchor = if (keepVisualTop && !shortHistory && !commitsReplyHeight(id)) {
                val layout = list.layoutInfo
                layout.replyTop(id)?.let { VisualWorkAnchor(anchor, it, layout.viewportSize.height) }
            } else null
        }
        anchor.historySettled = false
        anchor.resized = false
        anchor.releasePending = false
        val revision = ++anchor.disclosureRevision
        scope.launch {
            // Some disclosures leave both sizes unchanged.
            delay(DisclosureStartWaitMillis)
            if (anchored === anchor && anchor.disclosureRevision == revision && !anchor.resized) clearAnchor(anchor)
        }
    }

    fun activeWorkViewportOffset(): Float {
        val visual = visualAnchor ?: return 0f
        val layout = list.layoutInfo
        if (visual.owner.input != tail.inputGeneration || layout.viewportSize.height != visual.viewportHeight) return 0f
        // A measured height can differ from a forecast when a token wraps in this
        // frame. Hold the whole chat in place until the lazy list consumes the correction.
        return layout.replyTop(visual.owner.id)?.let { (visual.top - it).toFloat() } ?: 0f
    }

    private fun LazyListLayoutInfo.replyTop(id: String): Int? = visibleItemsInfo.firstOrNull { it.key == id }?.let {
        viewportSize.height - beforeContentPadding - it.offset - it.size
    }

    private fun clearAnchor(anchor: AnchoredResize) {
        anchored = null
        if (visualAnchor?.owner === anchor) visualAnchor = null
    }

    fun tailPixels(): Int = reservedTail.roundToInt()

    fun stageResizingBeforeMeasure(replyId: String, delta: Int) {
        // The outer height animator publishes the scroll correction while a batch is applying.
        if (commitsReplyHeight(replyId) || workBatchReplyId == replyId) return
        val anchor = anchorFor(replyId) ?: run {
            projectStreamingStage(replyId, delta)
            return
        }
        if (anchor.stageDelta == delta) return

        // The stage reports its next laid-out height from the animator, before the lazy list
        // reads the first visible item. A newer frame replaces any unmeasured prediction.
        anchor.stageDelta = delta
        anchor.historySettled = false
        updateAnchored(anchor)
    }

    private fun projectStreamingStage(id: String, delta: Int) {
        if (tail.following || tail.keepsReplyStart(id) || list.isScrollInProgress) return
        val previous = streamingStageFor(id)
        if ((previous?.delta ?: 0) == delta) return
        // requestScrollToItem updates the position immediately. Reuse the baseline for all
        // animators publishing against this layout so their forecasts replace one another.
        val before = previous?.before ?: tail.beforeResize()
        if (before.key != id) return
        streamingStage = StreamingStageResize(list.layoutInfo, before, delta)
        list.requestScrollToItem(before.index, before.offset + delta)
    }

    private fun streamingStageFor(id: String): StreamingStageResize? = streamingStage?.takeIf {
        it.before.key == id && it.before.input == tail.inputGeneration && it.layout === list.layoutInfo
    }

    fun workResized(id: String, shown: Int, scope: CoroutineScope, settled: Boolean) {
        val anchor = anchorFor(id) ?: return
        anchor.history = shown
        anchor.stageDelta = 0
        anchor.historySettled = settled
        updateAnchored(anchor)
        releaseWhenSettled(anchor, scope)
    }

    fun beforeWorkBatch(
        id: String, historyHeight: Int, answerHeight: Int, scope: CoroutineScope, scrollInput: Int,
    ) {
        workBatchReplyId = id
        if (scrollInput != tail.inputGeneration) return
        beforeToggle(id, historyHeight, answerHeight, null, scope, keepVisualTop = true)
        anchorFor(id)?.apply {
            stageDelta = 0
            updateAnchored(this)
        }
    }

    fun finishWorkBatch(id: String, scope: CoroutineScope) {
        if (workBatchReplyId != id) return
        workBatchReplyId = null
        anchorFor(id)?.let { releaseWhenSettled(it, scope) }
    }

    fun answerResized(id: String, shown: Int, target: Int, scope: CoroutineScope) {
        val anchor = anchorFor(id) ?: return
        anchor.answer = shown
        anchor.answerSettled = shown == target
        updateAnchored(anchor)
        releaseWhenSettled(anchor, scope)
    }

    private fun updateAnchored(anchor: AnchoredResize) {
        anchor.resized = true
        if (commitsReplyHeight(anchor.id)) return
        val growth = anchor.history + anchor.answer - anchor.originalHeight + anchor.stageDelta
        val tailChange = if (growth < 0) (-growth - anchor.toTail).coerceAtLeast(0).toFloat() else {
            -minOf(anchor.tail, growth.toFloat())
        }
        reservedTail = anchor.tail + tailChange
        val tailPixelsDelta = tailPixels() - anchor.tail.roundToInt()
        val offset = anchor.offset + growth + tailPixelsDelta
        // live→history completion shifts older indices (prepend 1→0); re-resolve by key.
        val index = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchor.key }?.index ?: anchor.index
        if (offset != anchor.appliedOffset && !list.isScrollInProgress) {
            list.requestScrollToItem(index, offset)
            anchor.appliedOffset = offset
        }
    }

    private fun releaseWhenSettled(anchor: AnchoredResize, scope: CoroutineScope) {
        if (!anchor.settled || anchor.releasePending || workBatchReplyId == anchor.id) return
        anchor.releasePending = true
        val revision = anchor.disclosureRevision
        scope.launch {
            // Let both height animations publish the current frame before releasing its anchor.
            withFrameNanos {}
            if (anchor.disclosureRevision != revision) return@launch
            if (anchored === anchor && anchor.settled) {
                val remaining = activeWorkViewportOffset().roundToInt()
                if (remaining != 0 && !list.isScrollInProgress) {
                    // Commit the measured residual to the list before dropping the visual pin.
                    list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset + remaining)
                    withFrameNanos {}
                }
                if (anchored === anchor && anchor.disclosureRevision == revision &&
                    anchor.settled && activeWorkViewportOffset() == 0f
                ) clearAnchor(anchor)
            }
            if (anchor.disclosureRevision == revision) anchor.releasePending = false
        }
    }

    private fun anchorFor(id: String): AnchoredResize? =
        anchored?.takeIf { it.id == id && it.input == tail.inputGeneration }

    fun ownsWorkResize(id: String): Boolean = anchorFor(id) != null

    fun streamingReplyResized(
        id: String, delta: Int, before: AuroraTailFollow.BeforeResize, scope: CoroutineScope, selected: Boolean,
    ) {
        if (delta == 0 || ownsWorkResize(id)) return
        // Already compensated pre-measure by the work height animator this frame.
        if (preCompensated.remove(id)) return
        tail.resized(id, delta, before, scope, selected)
    }

    fun beforeHtmlResize(id: String, delta: Int) {
        if (commitsReplyHeight(id)) return
        if (delta == 0 || list.isScrollInProgress || anchored != null) return
        val first = list.firstVisibleItemIndex
        val layout = list.layoutInfo
        val reply = layout.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        if (reply.index < first || !list.canScrollBackward && !list.canScrollForward) return

        val toTail = layout.visibleItemsInfo.firstOrNull { it.index == 0 }?.let { (-it.offset).coerceAtLeast(0) }
        val tailChange = when {
            delta > 0 -> -minOf(reservedTail.roundToInt(), delta)
            toTail != null -> (-delta - toTail).coerceAtLeast(0)
            else -> 0
        }
        tail.releaseReplyStart(id)
        htmlCompensated += id
        reservedTail += tailChange
        list.requestScrollToItem(first, list.firstVisibleItemScrollOffset + delta + tailChange)
    }

    fun consumeHtmlResize(id: String): Boolean = htmlCompensated.remove(id)

    /**
     * Compensates streaming work growth from the animator frame, before the list measures, so the
     * reading position does not jump for a frame. The matching post-measure [streamingReplyResized]
     * delta is suppressed via [preCompensated].
     */
    fun preCompensateWorkGrowth(id: String, delta: Int, scope: CoroutineScope) {
        if (commitsReplyHeight(id) || ownsWorkResize(id)) return
        val projected = streamingStageFor(id)
        if (projected != null) {
            streamingStage = null
            if (delta != 0) preCompensated += id
            if (delta != projected.delta) tail.resized(id, delta, projected.before, scope, selected = false)
            return
        }
        if (delta == 0) return
        preCompensated += id
        tail.resized(id, delta, tail.beforeResize(), scope, selected = false)
    }

    fun commitReplyHeight(id: String, delta: Int, selected: Boolean) {
        val hold = ownsWorkResize(id)
        if (tail.keepsReplyStart(id) || tail.following && !hold && !selected) return
        if (!list.canScrollBackward && !list.canScrollForward) return
        val before = tail.beforeResize()
        if (before.key != id) return
        val previousTail = tailPixels()
        if (hold && !list.isScrollInProgress) {
            val paddingChange = if (delta < 0) {
                // Only reserve space when shrinking would cross the tail.
                (-before.offset - delta).coerceAtLeast(0)
            } else {
                -minOf(previousTail, delta)
            }
            reservedTail += paddingChange
        }
        val correction = delta + tailPixels() - previousTail
        if (correction == 0) return
        if (list.isScrollInProgress) {
            list.dispatchRawDelta(correction.toFloat())
        } else {
            list.requestScrollToItem(before.index, before.offset + correction)
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y != 0f) {
            tail.userScroll()
            anchored = null
            visualAnchor = null
            streamingStage = null
            openingAnchor = null
        }
        if (source != NestedScrollSource.UserInput || available.y <= 0f || reservedTail <= 0f) return Offset.Zero
        // Shrinking the reverse list's bottom inset moves the rows down, in the direction of this gesture.
        val consumed = minOf(reservedTail, available.y)
        reservedTail -= consumed
        return Offset(0f, consumed)
    }

    private class AnchoredResize(
        val id: String,
        var history: Int,
        var answer: Int,
        val tail: Float,
        val index: Int,
        val key: Any?,
        val offset: Int,
        val toTail: Int,
        val input: Int,
    ) {
        val originalHeight = history + answer
        var historySettled = false
        var answerSettled = true
        var resized = false
        var releasePending = false
        var disclosureRevision = 0
        var stageDelta = 0
        val settled get() = historySettled && answerSettled
        var appliedOffset = offset
    }

    private class VisualWorkAnchor(val owner: AnchoredResize, val top: Int, val viewportHeight: Int)

    private class StreamingStageResize(
        val layout: LazyListLayoutInfo,
        val before: AuroraTailFollow.BeforeResize,
        val delta: Int,
    )
}

private const val DisclosureStartWaitMillis = 1000L

internal fun PaddingValues.withAuroraReflowInsets(tail: () -> Dp, above: () -> Dp): PaddingValues =
    object : PaddingValues by this {
        override fun calculateBottomPadding(): Dp = this@withAuroraReflowInsets.calculateBottomPadding() + tail()
        override fun calculateTopPadding(): Dp =
            (this@withAuroraReflowInsets.calculateTopPadding() - above()).coerceAtLeast(Dp.Hairline)
    }

@Composable
internal fun rememberAuroraWorkHeaderClearance(headerHeight: Int, expanded: Boolean): State<Int> {
    val target = when {
        !expanded -> 0
        headerHeight > 0 -> headerHeight
        else -> with(LocalDensity.current) { AuroraLayout.DesktopWorkHeaderHeight.roundToPx() }
    }
    return if (HbTheme.motion == HbMotionPreference.Reduced) {
        rememberUpdatedState(target)
    } else {
        animateIntAsState(target, tween(HbMotions.Default.ordinaryTransitionMs), label = "Work header clearance")
    }
}

internal fun Modifier.auroraWorkHeaderClearance(space: State<Int>): Modifier =
    layout { measurable, constraints ->
        val above = space.value.coerceAtMost(constraints.maxHeight)
        val reply = measurable.measure(constraints.offset(vertical = -above))
        layout(reply.width, reply.height + above) { reply.placeRelative(0, above) }
    }

@Composable
@ReadOnlyComposable
internal fun Modifier.auroraHeightMotion(
    durationMillis: Int,
    finalResize: Boolean,
    onResizeEnd: () -> Unit,
): Modifier =
    if (HbTheme.motion == HbMotionPreference.Reduced) this else animateContentSize(
        tween(if (finalResize) FinalResizeMillis else durationMillis),
        alignment = Alignment.TopStart,
        finishedListener = { _, _ -> onResizeEnd() },
    )

@Composable
internal fun auroraWorkHeightMotion(
    access: AuroraWorkAccess,
    finalResize: Boolean,
    onResizeEnd: () -> Unit,
    streaming: Boolean = false,
    followStageHeight: () -> Boolean = { false },
    onStageFrame: (height: Int, delta: Int, settled: Boolean) -> Unit = { _, _, _ -> },
    onFrame: (height: Int, target: Int) -> Unit,
): Modifier = auroraMeasuredHeightMotion(
    access.historyHeight, if (finalResize) FinalResizeMillis else HbMotions.Default.ordinaryTransitionMs,
    onResizeEnd, streaming = streaming, followStageHeight = followStageHeight, onStageFrame = onStageFrame,
    onFrame = onFrame,
)

internal class AuroraMeasuredHeight {
    var viewportWidth: Int = -1
    var displayed: Int = 0
    var openingFrame: Int? = null
    var isResizing: Boolean = false
    var applyingWorkBatch by mutableStateOf(false)
}

@Composable
internal fun auroraMeasuredHeightMotion(
    height: AuroraMeasuredHeight,
    duration: Int,
    onResizeEnd: () -> Unit,
    streaming: Boolean = false,
    minimumOpeningHeight: Int = 0,
    followStageHeight: () -> Boolean = { false },
    onStageFrame: (height: Int, delta: Int, settled: Boolean) -> Unit = { _, _, _ -> },
    onFrame: (height: Int, target: Int) -> Unit,
): Modifier {
    val animated = HbTheme.motion != HbMotionPreference.Reduced && !streaming
    val resize by rememberUpdatedState(onFrame)
    val finish by rememberUpdatedState(onResizeEnd)
    val immediate by rememberUpdatedState(!animated)
    val openingHeight by rememberUpdatedState(minimumOpeningHeight)
    // Latch the spec per resize episode: a mid-flight duration change (finalResize flipping
    // off one frame after completion) must not restart the tween and reset its velocity.
    val episodeDuration by rememberUpdatedState(duration)
    val followsStage by rememberUpdatedState(followStageHeight)
    val stageFrame by rememberUpdatedState(onStageFrame)
    val measure = remember(height) {
        AnimatedHeightElement(
            height, { immediate }, { openingHeight }, { followsStage() },
            onStageFrame = { shown, delta, settled -> stageFrame(shown, delta, settled) },
        ) { shown -> resize(shown, shown) }
    }
    val end = measure.target
    if (height.applyingWorkBatch) {
        LaunchedEffect(measure) {
            var previousFrame = withFrameNanos { it }
            while (true) {
                val nextFrame = withFrameNanos { it }
                val elapsed = (nextFrame - previousFrame) / 1_000_000f
                previousFrame = nextFrame
                val target = measure.target
                if (target < 0) continue
                val shown = height.displayed
                if (shown == target) {
                    resize(shown, target)
                    finish()
                    break
                }
                // Follow the latest measured height without restarting a tween for each token.
                val fraction = (elapsed / HbMotions.Default.smallStateChangeMs).coerceIn(0f, 1f)
                val delta = target - shown
                val step = (abs(delta) * fraction).roundToInt().coerceAtLeast(1)
                val next = shown + if (delta > 0) step else -step
                measure.setFrame(next)
                resize(next, target)
            }
        }
    } else if (end >= 0) {
        LaunchedEffect(end, animated, streaming, measure.openingRevision) {
            if (measure.target != end) return@LaunchedEffect
            if (streaming) {
                measure.setFrame(-1)
                return@LaunchedEffect
            }
            val start = height.displayed
            if (animated && start != end) {
                val duration = if (measure.seeded) FinalResizeMillis else episodeDuration
                Animatable(start, Int.VectorConverter).animateTo(end, tween(duration)) {
                    // A width reflow can settle the measured height before this effect is cancelled.
                    if (measure.target == end) {
                        measure.setFrame(value)
                        resize(value, end)
                    }
                }
                if (measure.target == end) finish()
            } else {
                measure.setFrame(end)
                resize(end, end)
            }
        }
    }
    return Modifier.clipToBounds().then(measure)
}

private const val FinalResizeMillis = 360

internal fun Message.auroraGapBefore(older: Message?, touch: Boolean): Dp {
    if (touch || older == null) return Dp.Hairline
    val related = (this is User) == (older is User) && promptRoot == older.promptRoot
    return if (related) AuroraLayout.RelatedMessageGap else AuroraLayout.DesktopMessageGap
}

private val Message.promptRoot: String
    get() = when (this) {
        is Reply -> promptId ?: id
        is User -> promptId ?: id
    }

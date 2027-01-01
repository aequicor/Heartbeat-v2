package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight

// Original display used by the pre-migration interaction and pixel regression tests.
internal class AnimatedHeightElement(
    private val height: AuroraMeasuredHeight,
    private val immediate: () -> Boolean,
    private val minimumOpeningHeight: () -> Int,
    private val followsStage: () -> Boolean,
    private val onStageFrame: (shown: Int, delta: Int, settled: Boolean) -> Unit,
    private val onImmediateResize: (Int) -> Unit,
) : ModifierNodeElement<AnimatedHeightElement.Node>() {

    var target by mutableIntStateOf(-1)
        private set
    var openingRevision by mutableIntStateOf(0)
        private set
    var seeded = false
        private set
    private var frame = -1
    private var node: Node? = null

    fun setFrame(frame: Int) {
        if (this.frame == frame) return
        this.frame = frame
        // Mark the row for measurement before the reverse list applies the matching scroll offset.
        node?.invalidateMeasurement()
    }

    override fun create(): Node = Node(this)

    override fun update(node: Node) {
        node.bind(this)
    }

    override fun equals(other: Any?): Boolean = this === other

    override fun hashCode(): Int = height.hashCode()

    class Node(private var owner: AnimatedHeightElement) : Modifier.Node(), LayoutModifierNode {

        private var measured = -1
        private var measuredWidth = -1
        private var viewportWidth = -1
        private var followingStage = false

        fun bind(element: AnimatedHeightElement) {
            owner.node = null
            owner = element
            measured = -1
            measuredWidth = -1
            viewportWidth = -1
            followingStage = false
            if (isAttached) owner.node = this
        }

        override fun onAttach() {
            owner.node = this
        }

        override fun onDetach() {
            owner.node = null
        }

        override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
            measurable.maxIntrinsicWidth(height)

        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val work = measurable.measure(constraints)
            val previous = measured
            measured = work.height
            val openingFrame = owner.height.openingFrame
            val availableWidth = owner.height.viewportWidth
            val widthReflow = openingFrame == null && viewportWidth >= 0 && availableWidth != viewportWidth &&
                work.width != measuredWidth && measured != previous
            viewportWidth = availableWidth
            measuredWidth = work.width
            val workBatch = owner.height.applyingWorkBatch
            val activeStage = !workBatch && openingFrame == null && owner.followsStage()
            val useStageHeight = !workBatch && openingFrame == null && (activeStage || followingStage)
            followingStage = activeStage
            val immediate = owner.immediate() || useStageHeight || widthReflow
            val previouslyShown = owner.height.displayed
            if (useStageHeight || widthReflow) {
                // Stage motion and width reflow both supply the visible height in this measure.
                owner.frame = -1
                owner.target = -1
            }
            // Immediate (streaming) resizes must not publish a target: that would recompose the
            // motion scope and restart its coroutine on every token for nothing.
            owner.height.openingFrame = null
            if (openingFrame != null && !immediate) {
                owner.frame = openingFrame
                owner.target = measured
                owner.seeded = true
                owner.openingRevision++
            } else if (previous >= 0 && (measured != previous || workBatch && owner.target < 0) && !immediate) {
                if (previous == 0) {
                    // A promoted result needs a visible first line before the height tween starts.
                    owner.frame = minOf(owner.minimumOpeningHeight(), measured)
                }
                owner.target = measured
                owner.seeded = false
            }
            val displayed = constraints.constrainHeight(when {
                immediate || owner.target < 0 -> measured
                owner.frame >= 0 -> owner.frame
                else -> owner.height.displayed
            })
            owner.height.displayed = displayed
            owner.height.isResizing = !immediate && owner.target >= 0 && displayed != owner.target
            if (useStageHeight || widthReflow) {
                owner.onStageFrame(displayed, displayed - previouslyShown, !activeStage)
            } else if (immediate && previous >= 0 && previous != displayed) {
                owner.onImmediateResize(displayed)
            }
            return layout(work.width, displayed) { work.placeRelative(0, 0) }
        }
    }
}

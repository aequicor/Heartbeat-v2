package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun Modifier.auroraCommitReplyHeight(
    id: String,
    reflow: AuroraHistoryReflow,
    selected: () -> Boolean,
): Modifier {
    val height = remember(id) { AuroraReplyHeight() }
    val hasSelection by rememberUpdatedState(selected)
    LaunchedEffect(height, reflow) {
        snapshotFlow { height.measured }.collect {
            if (height.measured == height.committed) return@collect
            withFrameNanos {
                val next = height.measured
                val delta = next - height.committed
                if (delta != 0) {
                    // Make the new height and the matching offset visible to the same list measure.
                    height.committed = next
                    reflow.commitReplyHeight(id, delta, selected = hasSelection())
                }
            }
        }
    }
    return drawWithContent {
        if (height.measured > height.committed) {
            // Hide content below the committed height while allowing the work header above the reply.
            clipRect(top = -size.height - AuroraLayout.DesktopTarget.toPx()) { this@drawWithContent.drawContent() }
        } else {
            drawContent()
        }
    }.then(height)
}

private class AuroraReplyHeight : LayoutModifier {

    var measured by mutableIntStateOf(-1)
        private set
    var committed by mutableIntStateOf(-1)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.minIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.maxIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.minIntrinsicHeight(width)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val content = measurable.measure(constraints)
        measured = content.height
        if (committed < 0) committed = content.height
        return layout(content.width, constraints.constrainHeight(committed)) { content.placeRelative(0, 0) }
    }
}

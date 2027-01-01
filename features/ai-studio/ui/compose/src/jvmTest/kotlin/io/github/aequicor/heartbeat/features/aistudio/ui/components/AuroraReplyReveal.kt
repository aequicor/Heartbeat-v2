@file:JvmName("LegacyAuroraReplyRevealKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.LayoutDirection
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun Modifier.auroraReplySurfaceArrival(touch: Boolean): Modifier {
    val workspaceInk = WorkspaceColors.current
    val arrival = LocalAuroraReplyArrival.current ?: return this
    val origin = remember { mutableStateOf(Offset.Unspecified) }
    return onGloballyPositioned { origin.value = it.positionInRoot() }.drawWithCache {
        val mask = Path()
        val radius = AuroraLayout.MessageRadius.toPx()
        val side = (if (touch) AuroraLayout.ContentInset else AuroraLayout.DesktopMessageHorizontalInset).toPx()
        val bottom = (if (touch) AuroraLayout.ContentInset else AuroraLayout.DesktopMessageVerticalInset).toPx()
        val stroke = AuroraLayout.Stroke.toPx()
        onDrawWithContent {
            val front = arrival.front()
            if (!front.isFinite()) {
                drawContent()
                return@onDrawWithContent
            }
            val position = origin.value
            if (position == Offset.Unspecified) return@onDrawWithContent
            val extent = arrival.visibleExtent(front) ?: return@onDrawWithContent
            val left = if (layoutDirection == LayoutDirection.Rtl) {
                (extent.left - position.x - side).coerceIn(0f, (size.width - 2 * radius).coerceAtLeast(0f))
            } else 0f
            val right = if (layoutDirection == LayoutDirection.Ltr) {
                (extent.right - position.x + side).coerceAtLeast(2 * radius).coerceAtMost(size.width)
            } else size.width
            val height = (extent.bottom - position.y + bottom).coerceAtLeast(2 * radius).coerceAtMost(size.height)
            val width = right - left
            if (height == size.height && width == size.width) drawContent()
            else if (width > stroke && height > stroke) {
                // Keep the reverse list's anchor while drawing only the area occupied by the reveal.
                mask.reset()
                mask.addRoundRect(RoundRect(Rect(left, 0f, right, height), CornerRadius(radius)))
                clipPath(mask) {
                    this@onDrawWithContent.drawContent()
                    drawRoundRect(
                        workspaceInk.MessageOutline, Offset(left + stroke / 2, stroke / 2),
                        Size(width - stroke, height - stroke), CornerRadius(radius - stroke / 2), style = Stroke(stroke),
                    )
                }
            }
        }
    }
}

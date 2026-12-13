package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme

/**
 * Empty workspace illustration: a window with a sidebar and an empty content orbit.
 *
 * The illustration is vector-only and drawn from theme roles, so it follows the appearance and stays
 * sharp at every scale. It is decorative by default; pass [contentDescription] only when the image
 * carries meaning that the surrounding text does not.
 */
@Composable
fun EmptyWorkspaceIllustration(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = HbTheme.colors
    Canvas(
        modifier = modifier
            .size(KitMetrics.IllustrationSize)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        val stroke = KitMetrics.IllustrationStroke.toPx()
        val inset = KitMetrics.IllustrationInset.toPx()
        val width = size.width - inset * 2
        val height = size.height - inset * 2
        val frame = Size(width, height)
        val origin = Offset(inset, inset)
        val corner = CornerRadius(size.minDimension * FrameCorner)

        drawRoundRect(
            color = colors.border.control,
            topLeft = origin,
            size = frame,
            cornerRadius = corner,
            style = Stroke(width = stroke),
        )
        val dividerX = origin.x + width * SidebarShare
        drawLine(
            color = colors.border.subtle,
            start = Offset(dividerX, origin.y),
            end = Offset(dividerX, origin.y + height),
            strokeWidth = stroke,
        )
        repeat(SidebarRows) { index ->
            val y = origin.y + height * (SidebarTop + index * SidebarStep)
            drawLine(
                color = if (index == 0) colors.selection.indicator else colors.border.subtle,
                start = Offset(origin.x + width * SidebarInset, y),
                end = Offset(dividerX - width * SidebarInset, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }

        val center = Offset(origin.x + width * ContentCenterX, origin.y + height * ContentCenterY)
        val orbit = size.minDimension * OrbitShare
        drawCircle(
            color = colors.accent.container,
            radius = orbit,
            center = center,
            style = Stroke(width = stroke * OrbitStrokeShare),
        )
        drawCircle(color = colors.accent.brand, radius = orbit * NodeShare, center = center)
        repeat(OrbitNodes) { index ->
            val angle = index * OrbitStep
            val node = Offset(
                x = center.x + orbit * kotlin.math.cos(angle),
                y = center.y + orbit * kotlin.math.sin(angle),
            )
            drawCircle(color = colors.accent.foreground, radius = orbit * NodeShare, center = node)
        }
        drawLine(
            color = colors.border.control,
            start = Offset(origin.x + width * LineStart, origin.y + height * LineTop),
            end = Offset(origin.x + width * LineStart, origin.y + height * LineTop + height * LineHeight),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.border.subtle,
            start = Offset(origin.x + width * LineStart, origin.y + height * LineTop),
            end = Offset(origin.x + width * LineEnd, origin.y + height * LineTop),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Approval seal illustration: a shield with a check, used by an empty approval queue.
 *
 * The shape is vector-only and uses the status roles; the check is a separate stroke so it stays
 * legible at small sizes and does not depend on a fill.
 */
@Composable
fun ApprovalSealIllustration(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = HbTheme.colors
    Canvas(
        modifier = modifier
            .size(KitMetrics.IllustrationSize)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        val stroke = KitMetrics.IllustrationStroke.toPx()
        val centerX = size.width / 2f
        val top = size.height * ShieldTop
        val shieldWidth = size.width * ShieldWidthShare
        val left = centerX - shieldWidth / 2f
        val right = centerX + shieldWidth / 2f
        val bodyBottom = size.height * ShieldBottom
        val tip = Offset(centerX, size.height * ShieldTip)

        val shield = androidx.compose.ui.graphics.Path().apply {
            moveTo(centerX, top)
            lineTo(right, top + size.height * ShieldShoulder)
            lineTo(right, bodyBottom)
            quadraticTo(centerX, tip.y, left, bodyBottom)
            lineTo(left, top + size.height * ShieldShoulder)
            close()
        }
        drawPath(
            path = shield,
            color = colors.status.success.container,
        )
        drawPath(
            path = shield,
            color = colors.status.success.foreground,
            style = Stroke(width = stroke),
        )
        val check = androidx.compose.ui.graphics.Path().apply {
            moveTo(centerX - shieldWidth * CheckLeft, size.height * CheckTop)
            lineTo(centerX - shieldWidth * CheckMiddle, size.height * CheckMiddleY)
            lineTo(centerX + shieldWidth * CheckRight, size.height * CheckBottom)
        }
        drawPath(
            path = check,
            color = colors.status.success.foreground,
            style = Stroke(width = stroke * CheckStrokeShare, cap = StrokeCap.Round),
        )
    }
}

private const val FrameCorner = 0.06f
private const val SidebarShare = 0.28f
private const val SidebarInset = 0.06f
private const val SidebarTop = 0.2f
private const val SidebarStep = 0.12f
private const val SidebarRows = 3
private const val ContentCenterX = 0.64f
private const val ContentCenterY = 0.48f
private const val OrbitShare = 0.16f
private const val OrbitStrokeShare = 1.4f
private const val NodeShare = 0.08f
private const val OrbitNodes = 3
private const val OrbitStep = 2.09f
private const val LineStart = 0.42f
private const val LineEnd = 0.84f
private const val LineTop = 0.74f
private const val LineHeight = 0.1f
private const val ShieldTop = 0.18f
private const val ShieldBottom = 0.68f
private const val ShieldTip = 0.88f
private const val ShieldWidthShare = 0.38f
private const val ShieldShoulder = 0.12f
private const val CheckLeft = 0.22f
private const val CheckMiddle = 0.04f
private const val CheckRight = 0.26f
private const val CheckTop = 0.46f
private const val CheckMiddleY = 0.58f
private const val CheckBottom = 0.36f
private const val CheckStrokeShare = 1.2f

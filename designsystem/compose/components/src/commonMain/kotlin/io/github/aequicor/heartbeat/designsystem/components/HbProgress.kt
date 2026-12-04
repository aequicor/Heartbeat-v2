@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

/**
 * Progress of a bounded operation (HB-DS-026).
 *
 * [progress] is a fraction of a meaningful denominator; `null` renders an indeterminate bar,
 * because a spinner must not invent a percentage. The value is exposed through
 * `progressBarRangeInfo`, so the state is announced without reading the moving bar. [label] names
 * the operation and becomes the accessible name of the progress indicator; the visible label is
 * kept for sighted users but excluded from the accessibility tree, so the operation is not
 * announced twice. The infinite animation runs only in the indeterminate state.
 */
@Composable
fun HbProgress(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    label: String? = null,
) {
    val colors = HbTheme.colors
    val fraction = progress?.coerceIn(0f, 1f)
    val indeterminatePosition = if (fraction == null) rememberIndeterminatePosition() else null

    Column(modifier = modifier) {
        if (label != null) {
            BasicText(
                text = label,
                style = HbTypography.Caption,
                color = { colors.text.secondary },
                modifier = Modifier
                    .padding(bottom = HbSpacing.Xs)
                    .clearAndSetSemantics { },
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(TRACK_HEIGHT)
                .semantics {
                    if (label != null) contentDescription = label
                    progressBarRangeInfo = if (fraction == null) {
                        ProgressBarRangeInfo.Indeterminate
                    } else {
                        ProgressBarRangeInfo(fraction, 0f..1f)
                    }
                },
        ) {
            val corner = CornerRadius(size.height / 2f)
            drawRoundRect(color = colors.border.subtle, size = size, cornerRadius = corner)
            val segmentWidth = size.width * (fraction ?: IndeterminateSegment)
            val travel = size.width - segmentWidth
            val position = indeterminatePosition?.value ?: 0f
            val left = travel * if (layoutDirection == LayoutDirection.Rtl) 1f - position else position
            drawRoundRect(
                color = colors.accent.brand,
                topLeft = Offset(left, 0f),
                size = Size(segmentWidth, size.height),
                cornerRadius = corner,
            )
        }
    }
}

private val TRACK_HEIGHT = 4.dp

private const val IndeterminateSegment = 0.3f

private val IndeterminateTravelMs = HbMotions.Default.deliberateTransitionMs * 3

private val IndeterminateEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

@Composable
private fun rememberIndeterminatePosition(): State<Float>? {
    if (HbTheme.motion == HbMotionPreference.Reduced) {
        return null
    }
    val transition = rememberInfiniteTransition(label = "progress")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = IndeterminateTravelMs,
                easing = IndeterminateEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "progressOffset",
    )
}

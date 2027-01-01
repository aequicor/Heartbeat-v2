@file:JvmName("LegacyAuroraHistoryReflowKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Message
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import kotlin.math.abs
import kotlin.math.roundToInt
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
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

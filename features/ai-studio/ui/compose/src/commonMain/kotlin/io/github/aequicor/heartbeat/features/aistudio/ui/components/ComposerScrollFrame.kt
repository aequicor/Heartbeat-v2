package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextRange
import kotlin.math.roundToInt
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

/** The track is a sibling of the input so a thumb drag cannot also start a text selection. */
@Composable
internal fun ComposerScrollFrame(
    scroll: ScrollState,
    touch: Boolean,
    modifier: Modifier = Modifier,
    window: TextRange = TextRange.Zero,
    sourceLength: Int = 0,
    onSeek: (Int) -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    val overflowing by remember(scroll) {
        derivedStateOf { scroll.viewportSize > 0 && scroll.maxValue in 1 until Int.MAX_VALUE }
    }
    val virtual = window.length < sourceLength
    val show = overflowing || virtual
    Box(modifier) {
        // Reserve the track once so overflow never reflows the previous lines.
        content(Modifier.fillMaxWidth().padding(end = Layout.NavigationTrack))
        if (show) {
            ComposerScrollTrack(
                scroll, touch, modifier = Modifier.align(Alignment.CenterEnd),
                viewport = { scroll.draftViewport(window, sourceLength) },
                onMove = { fraction, span ->
                    if (virtual) {
                        val offset = if (fraction >= 1f) sourceLength else {
                            ((sourceLength - span) * fraction).roundToInt()
                        }
                        onSeek(offset.coerceIn(0, sourceLength))
                    } else {
                        scroll.dispatchRawDelta(fraction * scroll.maxValue - scroll.value)
                    }
                },
            )
        }
    }
}

// A windowed draft only measures the nearby lines. Estimate its visible text span
// from that slice, keeping both ends of the full source reachable in a single drag.
private fun ScrollState.draftViewport(window: TextRange, length: Int): AuroraScrollbarViewport {
    val height = maxValue.toDouble() + viewportSize
    if (window.length == length) {
        return AuroraScrollbarViewport(height.toInt(), value.toDouble(), value.toDouble() + viewportSize)
    }
    val units = window.length / height.coerceAtLeast(1.0)
    val start = window.start + units * value
    return AuroraScrollbarViewport(length, start, start + units * viewportSize)
}

@Composable
private fun ComposerScrollTrack(
    scroll: ScrollState,
    touch: Boolean,
    viewport: () -> AuroraScrollbarViewport,
    onMove: (Float, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentViewport by rememberUpdatedState(viewport)
    val seek by rememberUpdatedState(onMove)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var dragging by remember(scroll) { mutableStateOf(false) }
    val height = with(LocalDensity.current) { scroll.viewportSize.toDp() }
    val ink = WorkspaceColors.current.Ink
    Canvas(
        modifier.width(Layout.NavigationTrack).height(height)
            .semantics {
                contentDescription = "Прокрутка сообщения"
                progressBarRangeInfo = ProgressBarRangeInfo(currentViewport().progress, 0f..1f)
                setProgress {
                    seek(it.coerceIn(0f, 1f), currentViewport().visibleSpan)
                    true
                }
            }
            .hoverable(interaction)
            .scrollable(scroll, Orientation.Vertical, reverseDirection = true)
            .pointerInput(scroll) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val view = currentViewport()
                    val thumb = view.thumb(size.height.toFloat(), Layout.ScrollbarMinThumb.toPx())
                    val travel = size.height - thumb.length
                    if (travel <= 0f) return@awaitEachGesture
                    val grab = down.position.y - thumb.top
                    val within = grab in 0f..thumb.length
                    val offset = if (within) grab else thumb.length / 2f
                    down.consume()
                    dragging = true
                    try {
                        var change = down
                        while (change.pressed) {
                            if (change !== down || !within) {
                                seek(((change.position.y - offset) / travel).coerceIn(0f, 1f), view.visibleSpan)
                            }
                            change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                        }
                    } finally {
                        dragging = false
                    }
                }
            },
    ) {
        val thumb = currentViewport().thumb(size.height, Layout.ScrollbarMinThumb.toPx())
        drawAuroraThumb(thumb, dragging, hovered, touch && scroll.isScrollInProgress, ink)
    }
}

private fun AuroraScrollbarViewport.thumb(height: Float, minimum: Float): AuroraScrollbarThumb {
    val length = (height * visibleSpan / total.coerceAtLeast(1)).toFloat().coerceIn(minOf(height, minimum), height)
    return AuroraScrollbarThumb((height - length) * progress, length)
}

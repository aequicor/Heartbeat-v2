package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Delivery
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Message
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

internal fun Density.auroraMessageColumnWidth(width: Int, readingWidth: Dp, maxColumnWidth: Dp, touch: Boolean): Int {
    val reading = if (readingWidth.value.isFinite()) minOf(width, readingWidth.roundToPx()) else width
    val wideEdge = AuroraLayout.FrameRadius.roundToPx() + AuroraLayout.SmallGap.roundToPx()
    val edge = if (reading >= AuroraLayout.Transcript.roundToPx() + wideEdge * 2) wideEdge
    else AuroraLayout.PaneGap.roundToPx()
    val resizeInset = if (touch || width <= AuroraLayout.ReadingMinWidth.roundToPx()) 0 else {
        (AuroraReadingScrollbarGutter + AuroraLayout.Space).roundToPx() - (width - reading) / 2
    }
    return (reading - maxOf(edge, resizeInset) * 2).coerceIn(0, maxColumnWidth.roundToPx())
}

internal val Message.failed: Boolean
    get() = when (this) {
        is User -> delivery == Delivery.Failed
        is Reply -> status == ReplyStatus.Failed
    }

@file:JvmName("LegacyAuroraWorkDetailContentKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun AuroraWorkDetailContent(
    event: WorkEvent, touch: Boolean, selection: SelectionState, textInsets: PaddingValues?,
) {
    val workspaceInk = AuroraColors.current
    val color = if (touch) workspaceInk.WorkInk else workspaceInk.DesktopInk
    if (event.details.isBlank()) {
        if (event.command == null || event.status == StepStatus.Current) {
            val detail = if (event.kind != WorkEventKind.Thinking && event.status != StepStatus.Current &&
                !event.hasUnloadedDetails
            ) "Инструмент не вернул вывод." else event.detailText
            AuroraWorkText(detail, AuroraWorkRole.Detail, WorkDetailWidth, color = color)
        }
        return
    }
    key(event.id) {
        val body: @Composable () -> Unit = {
            when {
                event.detailsFormat == DetailFormat.Markdown ->
                    CompositionLocalProvider(LocalAuroraRichInk provides WorkDetailRichInk) {
                        AuroraMarkdownContent(
                            event.detailText, event.markdownDetails, selection,
                            HbTypography.Detail.copy(color = color), touch,
                            WorkMarkdownIntrinsicSize, streaming = event.status == StepStatus.Current,
                            textInsets = textInsets,
                        )
                    }
                event.detailsFormat == DetailFormat.Code ->
                    AuroraReplyText(event.detailText, WorkDetailWidth, HbTypography.Code.copy(color = color))
                !touch && event.kind == WorkEventKind.Thinking ->
                    AuroraThinkingBody(event.id, event.detailText, selection)
                event.kind == WorkEventKind.Thinking -> {
                    val tail = remember { ThinkingTextTail() }
                    AuroraReplyText(event.detailText, WorkDetailWidth.then(tail.modifier),
                        HbTypography.Detail.copy(color = color), onTextLayout = tail::update)
                }
                else -> AuroraReplyText(event.detailText, WorkDetailWidth, HbTypography.Detail.copy(color = color))
            }
        }
        if (workTextRevealEnabled()) {
            AuroraWorkReveal(animateInitial = true, streaming = event.status == StepStatus.Current, content = body)
        } else AuroraReplyReveal(streaming = event.status == StepStatus.Current, content = body)
    }
}

// A paragraph wraps within the reply; its unwrapped length must not set the card width.
internal object WorkDetailWidth : LayoutModifier {
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.minIntrinsicWidth(height)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints) =
        measurable.measure(constraints).let { detail ->
            layout(detail.width, detail.height) { detail.placeRelative(0, 0) }
        }
}

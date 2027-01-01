package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val CaptionSize = 13

@Composable
internal fun ProgressStatus(feed: ProgressFeed, onRequests: () -> Unit, onStop: (() -> Unit)?) {
    if (feed.status.isBlank() && !feed.awaitingReply && onStop == null) return
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.QueueRowHeight).padding(horizontal = Layout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkillText(
            feed.status,
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            bold = true, size = CaptionSize,
        )
        if (feed.awaitingReply) SkillButton("Ответить на запрос", onRequests, primary = true)
        if (onStop != null) SkillButton("Остановить", onStop)
    }
}

@Composable
internal fun ProgressOutcome(feed: ProgressFeed, stage: WorkStage?, events: List<Activity>) {
    val authoringInk = Tokens.current
    val result = feed.result
    Column(verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
        when {
            result == null -> {
                feed.failure?.let { SkillFailurePanel(it) }
                if (events.isEmpty() && feed.failure == null) {
                    SkillText(progressHint(stage, feed.live), size = CaptionSize, color = authoringInk.FieldMuted)
                }
            }
            stage == WorkStage.Assessment ->
                SelectionContainer { SkillExecutionReport(result, feed.criteria, feed.rubric) }
            events.none { it.kind == "message" && it.phase == "Исполнение" } && result.executorResponse.isNotBlank() ->
                SelectionContainer { SkillMarkdown(result.executorResponse) }
        }
    }
}

private fun progressHint(stage: WorkStage?, live: Boolean): String = if (stage == WorkStage.Assessment) {
    if (live) "Ожидаем сообщения оценщика." else "События оценки не сохранены."
} else {
    if (live) "Ожидаем первые сообщения и действия агента." else "События не сохранены."
}

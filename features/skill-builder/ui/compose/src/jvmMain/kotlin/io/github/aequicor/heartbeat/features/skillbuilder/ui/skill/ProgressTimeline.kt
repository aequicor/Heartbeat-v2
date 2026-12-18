package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val TaskWidth = 0.8f
private const val ExpandedAngle = 180f
private const val CaptionSize = 13
private const val PreviewLines = 2

@Composable
@Suppress("NoNullableLambdaWithDefaultNull") // Null means this surface has no stop action.
internal fun ProgressTimeline(
    feed: ProgressFeed,
    onRequests: () -> Unit,
    stage: WorkStage?,
    modifier: Modifier = Modifier,
    onStop: (() -> Unit)? = null,
) {
    val events = feed.eventsFor(stage)
    val list = key(stage) { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { Tokens.QueueRowHeight.roundToPx() }
    val atEnd by remember(list, threshold) { derivedStateOf { list.nearEnd(threshold) } }
    var follow by rememberSaveable { mutableStateOf(feed.live) }
    var selectedSubagent by remember { mutableStateOf<Subagent?>(null) }
    val end = events.size + when (stage) {
        WorkStage.Assessment -> 1
        WorkStage.Execution, null -> 2
    }
    LaunchedEffect(list, threshold) {
        // Observe actual movement, not an increase in document height from the latest streaming message.
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.drop(1).collect {
            follow = list.nearEnd(threshold)
        }
    }
    LaunchedEffect(feed.events, feed.result?.id, stage) {
        if (follow && !list.isScrollInProgress) list.scrollToItem(end)
    }
    Column(modifier) {
        ProgressStatus(feed, onRequests, onStop)
        if (feed.subagents.isNotEmpty()) SubagentStrip(feed.subagents) { selectedSubagent = it }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(Layout.ContentInset),
                verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
            ) {
                if (stage != WorkStage.Assessment) {
                    item(key = "task") { TaskPreview(feed.taskLabel, feed.task) { follow = false } }
                }
                itemsIndexed(
                    events, key = { _, event -> "event-${event.phase}-${event.id}" },
                ) { index, event ->
                    val previous = events.take(index).lastOrNull { it.kind != "prompt" }?.phase
                    val heading = stage == null && event.kind != "prompt" && previous != event.phase
                    ProgressEvent(event, heading) { follow = false }
                }
                item(key = "outcome") { ProgressOutcome(feed, stage, events) }
                item(key = "end") { Spacer(Modifier.height(Layout.Stroke)) }
            }
            if (feed.live && !atEnd) {
                SkillButton("К последним событиям", {
                    scope.launch {
                        list.scrollToItem(end)
                        follow = true
                    }
                }, Modifier.align(Alignment.BottomCenter).padding(Layout.Space), primary = true)
            }
        }
    }
    val subagent = selectedSubagent
    if (subagent != null) SubagentDialog(subagent) { selectedSubagent = null }
}

@Composable
private fun SubagentStrip(subagents: List<Subagent>, onOpen: (Subagent) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset, vertical = Layout.SmallGap),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        SkillText("Субагенты", bold = true, size = CaptionSize)
        subagents.forEach { subagent ->
            SkillButton(
                "${subagent.title} · ${subagent.status()}",
                { onOpen(subagent) },
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SubagentDialog(subagent: Subagent, onClose: () -> Unit) {
    SkillDialog("Субагент · ${subagent.title}", onClose) {
        SkillText(subagent.description ?: subagent.status(), size = CaptionSize, color = Tokens.FieldMuted)
        if (subagent.events.isEmpty()) {
            SkillText("События субагента ещё не получены.", size = CaptionSize, color = Tokens.FieldMuted)
        } else {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                    subagent.events.forEach { event ->
                        SkillText(event.title, bold = true, size = CaptionSize)
                        if (event.detail.isNotBlank()) SkillCode(event.detail)
                    }
                }
            }
        }
    }
}

private fun Subagent.status(): String = when (activity) {
    Subagent.Activity.Running -> "выполняется"
    Subagent.Activity.RequiresAction -> "нужен ответ"
    Subagent.Activity.Idle -> "завершён"
    Subagent.Activity.Unknown -> "состояние неизвестно"
}

private fun LazyListState.nearEnd(threshold: Int): Boolean {
    val layout = layoutInfo
    val last = layout.visibleItemsInfo.lastOrNull() ?: return true
    return !canScrollForward || (last.index >= layout.totalItemsCount - 2 &&
        last.offset + last.size <= layout.viewportEndOffset + threshold)
}

@Composable
private fun ProgressStatus(feed: ProgressFeed, onRequests: () -> Unit, onStop: (() -> Unit)?) {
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
internal fun TaskPreview(label: String, task: String, onRead: () -> Unit) {
    if (task.isBlank()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        SkillText(label, size = CaptionSize, color = Tokens.FieldMuted)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Row(
                Modifier.fillMaxWidth(if (expanded) 1f else TaskWidth)
                    .clip(RoundedCornerShape(Tokens.DialogRadius)).background(Tokens.ControlSurface)
                    .semantics {
                        contentDescription = label
                        stateDescription = if (expanded) "Развёрнута" else "Свёрнута"
                    }.clickable(role = Role.Button) {
                        expanded = !expanded
                        if (expanded) onRead()
                    }.padding(Layout.ContentInset),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (expanded) {
                    Box(Modifier.weight(1f)) { SelectionContainer { SkillMarkdown(task) } }
                } else {
                    BasicText(
                        task, Modifier.weight(1f), maxLines = PreviewLines, overflow = TextOverflow.Ellipsis,
                        style = HbTypography.Body.copy(
                            color = Tokens.MatrixInk, fontSize = Tokens.BodySize,
                            lineHeight = Tokens.BodyLineHeight,
                        ),
                    )
                }
                HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) ExpandedAngle else 0f),
                    tint = Tokens.FieldMuted, size = Layout.MessageMenuChevron)
            }
        }
    }
}

@Composable
private fun ProgressOutcome(feed: ProgressFeed, stage: WorkStage?, events: List<Activity>) {
    val result = feed.result
    Column(verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
        if (stage == WorkStage.Assessment) {
            if (result != null) SelectionContainer { SkillExecutionReport(result, feed.criteria, feed.rubric) }
            else {
                feed.failure?.let { SkillFailurePanel(it) }
                if (events.isEmpty() && feed.failure == null) {
                    val hint = if (feed.live) "Ожидаем сообщения оценщика." else "События оценки не сохранены."
                    SkillText(hint, size = CaptionSize, color = Tokens.FieldMuted)
                }
            }
        } else {
            if (result == null) feed.failure?.let { SkillFailurePanel(it) }
            if (result != null) {
                val answered = events.any { it.kind == "message" && it.phase == "Исполнение" }
                if (!answered && result.executorResponse.isNotBlank()) {
                    SelectionContainer { SkillMarkdown(result.executorResponse) }
                }
            } else if (events.isEmpty() && feed.failure == null) {
                val hint = if (feed.live) "Ожидаем первые сообщения и действия агента." else "События не сохранены."
                SkillText(hint, size = CaptionSize, color = Tokens.FieldMuted)
            }
        }
    }
}

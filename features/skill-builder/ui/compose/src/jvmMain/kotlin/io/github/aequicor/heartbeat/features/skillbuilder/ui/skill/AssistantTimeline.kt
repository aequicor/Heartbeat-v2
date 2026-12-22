package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChat
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantMessage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantReport

private const val UserWidth = 0.82f

@Composable
internal fun AssistantTimeline(
    state: SkillState,
    dispatchers: SkillDispatchers,
    edit: AssistantDraft.Review,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chat = state.assistant
    val messages = remember(chat.messages) { groupMessages(chat.messages) }
    val proposal = chat.proposal
    // An empty turn during discovery must not replay the wizard's last execution.
    val events = chat.activity
    val available = state.assistantAvailable && !edit.editing
    val current = state.current ?: return
    val snapshot = state.run?.takeIf { it.inputs.id == current.id }
    val latest = chat.messages.lastOrNull()?.id
    val empty = messages.isEmpty() && !chat.running && proposal == null
    val status = state.assistantStatus()
    val count = messages.size + listOf(empty, events.isNotEmpty(), proposal != null, status != null).count { it }
    val history = rememberAssistantHistory(chat, events, count)
    val showChild = key(current.id) {
        rememberSubagentViewer {
            val archive = chat.messages.asReversed().asSequence().flatMap { it.activity }
            (events.asSequence() + archive).mapNotNull { it.subagent }
        }
    }
    LazyColumn(
        modifier.fillMaxWidth(), state = history,
        contentPadding = PaddingValues(start = Layout.PaneGap, end = Layout.PaneGap, top = Layout.PaneGap),
        verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
    ) {
        if (empty) item {
            SkillText("Опишите задачу или прикрепите файлы. Агент предложит изменения для этого эксперимента.",
                color = Tokens.FieldMuted)
        }
        items(messages, key = { it.first().id }) { group ->
            val message = group.first()
            if (message.rejected) {
                RejectedBranch(group, dispatchers, snapshot, chat.reports)
            } else {
                val showOptions = message.id == latest && available && chat.unsent == null
                AssistantEntry(message, dispatchers, snapshot, chat.reports, showOptions) { answer ->
                    onAction(Assistant.Send(current.id, answer))
                }
            }
        }
        if (events.isNotEmpty()) item {
            SubagentList(events.mapNotNull { it.subagent }, showChild)
            AgentActivity(events, live = chat.running)
        }
        if (proposal != null) item(key = "review-${proposal.id}") {
            val reply = chat.messages.lastOrNull { !it.user && !it.rejected }
            val showSummary = proposal.summary.isNotBlank() && proposal.summary != reply?.text
            AssistantReview(proposal, edit, state, showSummary, onAction)
        }
        if (status != null) item(key = "assistant-status") { AssistantStatus(chat, status, onRequests) }
    }
}

@Composable
private fun rememberAssistantHistory(chat: AssistantChat, events: List<Activity>, count: Int): LazyListState {
    val history = rememberLazyListState()
    LaunchedEffect(chat.messages.lastOrNull()?.id, chat.proposal?.id, chat.running, chat.error) {
        if (count > 0) history.scrollToItem(count - 1)
    }
    if (chat.running) {
        // Follow live progress while the status row is visible, without jumping away from earlier messages.
        LaunchedEffect(events.lastOrNull(), chat.status) {
            val visible = history.layoutInfo.visibleItemsInfo.lastOrNull()
            if (visible?.key == "assistant-status") history.scrollToItem(visible.index)
        }
    }
    return history
}

private fun groupMessages(messages: List<AssistantMessage>): List<List<AssistantMessage>> {
    val groups = mutableListOf<MutableList<AssistantMessage>>()
    for (message in messages) {
        val previous = groups.lastOrNull()
        if (message.rejected && previous?.lastOrNull()?.rejected == true) previous.add(message)
        else groups.add(mutableListOf(message))
    }
    return groups
}

@Composable
private fun RejectedBranch(
    messages: List<AssistantMessage>,
    dispatchers: SkillDispatchers,
    snapshot: ExecutionSnapshot?,
    reports: Map<String, AssistantReport>,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        RuleDisclosure("Отклонено", expanded) { expanded = !expanded }
        if (expanded) messages.forEach { AssistantEntry(it, dispatchers, snapshot, reports, false) {} }
    }
}

@Composable
private fun AssistantEntry(
    message: AssistantMessage,
    dispatchers: SkillDispatchers,
    snapshot: ExecutionSnapshot?,
    reports: Map<String, AssistantReport>,
    showOptions: Boolean,
    onAnswer: (String) -> Unit,
) {
    val bubble = if (message.user) {
        Modifier.fillMaxWidth(UserWidth).background(Tokens.ControlSurface, RoundedCornerShape(Layout.PaneGap))
            .padding(Layout.ContentInset)
    } else Modifier.fillMaxWidth()
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.user) Alignment.End else Alignment.Start,
    ) {
        Column(bubble, verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            if (message.activity.isNotEmpty()) {
                SubagentBlock(message.activity.mapNotNull { it.subagent })
                AgentActivity(message.activity, live = false)
            }
            if (message.text.isNotBlank()) SelectionContainer { SkillMarkdown(message.text) }
            message.files.forEach { SentFile(it, dispatchers) }
            val sources = remember(message.reportId, message.reportIds) {
                (message.reportIds + listOfNotNull(message.reportId)).filter(String::isNotBlank).distinct()
            }
            sources.forEach { id ->
                key(id) { ReportSourceLink(id, snapshot, reports[id]) }
            }
            if (showOptions && message.options.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                    verticalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    message.options.forEach { option -> SkillButton(option, { onAnswer(option) }) }
                }
            }
        }
    }
}

@Composable
private fun SentFile(file: PromptAttachment, dispatchers: SkillDispatchers) {
    val image = rememberAttachmentImage(file, LocalSkillAttachmentFiles.current, dispatchers)
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        if (image != null) {
            AttachmentPicture(image, file.name, dispatchers, Modifier.fillMaxWidth().heightIn(max = Tokens.TaskHeight))
        }
        SkillText("${file.name} · ${file.typeAndSize()}", size = 12, color = Tokens.FieldMuted)
        file.description?.let { SkillText(it, size = 12) }
    }
}

@Composable
private fun ReportSourceLink(id: String, snapshot: ExecutionSnapshot?, archived: AssistantReport?) {
    val live = remember(id, snapshot) {
        snapshot?.results?.singleOrNull { it.id == id }?.let { result ->
            AssistantReport(
                executionId = id,
                label = snapshot.variantFor(result)?.name ?: "Исходное окружение",
                number = result.number,
                criteria = snapshot.criteria,
                evidence = result.evidence,
                markdown = result.reportMarkdown.ifBlank { result.response },
                quality = result.quality,
            )
        }
    }
    val report = live ?: archived?.takeIf { it.executionId == id }
    if (report == null) {
        SkillText("Источник · предыдущий отчёт недоступен", size = 12, color = Tokens.FieldMuted)
        return
    }
    val prefix = if (live == null) "Предыдущий отчёт" else "Отчёт"
    val title = "$prefix · ${report.label} · №${report.number}"
    var open by remember(id) { mutableStateOf(false) }
    SkillButton(title, { open = true })
    if (open) ReportSourceDialog(title, report) { open = false }
}

@Composable
private fun ReportSourceDialog(title: String, report: AssistantReport, onClose: () -> Unit) {
    SkillDialog(title, onClose) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                val score = report.quality?.let { "${it.skillPoints()}%" } ?: "нет данных"
                SkillText("Оценка · $score", bold = true)
                report.evidence.forEachIndexed { index, evidence ->
                    if (evidence.isNotBlank()) {
                        report.criteria.getOrNull(index)?.let { SkillText(it, bold = true) }
                        SkillMarkdown(evidence)
                    }
                }
                SkillMarkdown(report.markdown.ifBlank { "Нет текста отчёта." })
            }
        }
    }
}

@Composable
private fun AgentActivity(rows: List<Activity>, live: Boolean) {
    val events = rows.filter { it.subagent == null }
    if (events.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val last = events.last()
    val title = if (live) "Ход работы" else "Ход работы · ${events.size}"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RuleDisclosure(title, expanded) { expanded = !expanded }
        if (expanded) {
            events.forEach { event -> ProgressEvent(event, heading = false) {} }
        } else if (live) {
            if (last.kind == "message") SkillMarkdown(last.title)
            else SkillText(last.title, color = Tokens.FieldMuted, size = 13)
        }
    }
}

private fun SkillState.assistantStatus(): String? = when {
    assistant.requests.isNotEmpty() -> "Агент ждёт ответа"
    assistant.running -> assistant.status ?: "Агент работает…"
    assistant.error != null -> assistant.error
    blocked && !seriesRunning -> "Проверьте состояние рабочей папки."
    !assistantAvailable -> "Дождитесь завершения текущей операции."
    else -> assistant.status
}

@Composable
private fun AssistantStatus(chat: AssistantChat, status: String, onRequests: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        if (chat.running) WorkingRobot(ink = Tokens.Ink)
        SkillText(status, Modifier.weight(1f), size = 13, color = Tokens.HeaderMuted)
        if (chat.requests.isNotEmpty()) SkillButton("Ответить", onRequests, primary = true)
    }
}

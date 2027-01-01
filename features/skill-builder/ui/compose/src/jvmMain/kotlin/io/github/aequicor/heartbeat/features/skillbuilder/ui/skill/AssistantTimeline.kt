package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChat
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantMessage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantReport
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

internal fun groupMessages(messages: List<AssistantMessage>): List<List<AssistantMessage>> {
    val groups = mutableListOf<MutableList<AssistantMessage>>()
    for (message in messages) {
        val previous = groups.lastOrNull()
        if (message.rejected && previous?.lastOrNull()?.rejected == true) previous.add(message)
        else groups.add(mutableListOf(message))
    }
    return groups
}

@Composable
internal fun ReportSourceLink(id: String, snapshot: ExecutionSnapshot?, archived: AssistantReport?) {
    val authoringInk = Tokens.current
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
        SkillText("Источник · предыдущий отчёт недоступен", size = 12, color = authoringInk.FieldMuted)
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

internal fun SkillState.assistantStatus(): String? = when {
    assistant.requests.isNotEmpty() -> "Агент ждёт ответа"
    assistant.running -> assistant.status ?: "Агент работает…"
    assistant.error != null -> assistant.error
    blocked && !seriesRunning -> "Проверьте состояние рабочей папки."
    !assistantAvailable -> "Дождитесь завершения текущей операции."
    else -> assistant.status
}

@Composable
internal fun AssistantStatus(chat: AssistantChat, status: String, onRequests: () -> Unit) {
    val authoringInk = Tokens.current
    Row(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        if (chat.running) WorkingRobot(ink = authoringInk.Ink)
        SkillText(status, Modifier.weight(1f), size = 13, color = authoringInk.HeaderMuted)
        if (chat.requests.isNotEmpty()) SkillButton("Ответить", onRequests, primary = true)
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.DraftChat
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun ChatStatus(status: String, active: Boolean, hasRequests: Boolean, onRequests: () -> Unit) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        if (active) WorkingRobot()
        SkillText(status, Modifier.weight(1f), size = 13,
            color = if (active) authoringInk.HeaderMuted else workspaceInk.Warning)
        if (hasRequests) SkillButton("Ответить", onRequests, primary = true)
    }
}

internal fun draftChatStatus(chat: DraftChat?): String? = when {
    !chat?.requests.isNullOrEmpty() -> "Агент ждёт ответа"
    chat?.running == true -> "Агент работает…"
    else -> chat?.error
}

@Composable
internal fun ReviewContext(row: ExecutionResult, version: Int?) {
    val authoringInk = Tokens.current
    var show by remember(row.id) { mutableStateOf(false) }
    val label = version?.let { "Версия $it · Повтор ${row.number}" } ?: "Повтор ${row.number}"
    Row(
        Modifier.fillMaxWidth().background(authoringInk.ControlSurface, SkillUi.shape).padding(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText("Ручная проверка", size = 12, color = authoringInk.FieldMuted)
            SkillText(label, bold = true, size = 13)
        }
        SkillButton("Контекст проверки", { show = true })
    }
    if (show) {
        SkillDialog("Контекст проверки · $label", { show = false }) {
            if (row.feedback.isNotBlank()) {
                SkillText("Выбранные правки", bold = true)
                SkillCode(row.feedback)
            }
            if (row.response.isNotBlank()) {
                SkillText("Ответ исполнителя", bold = true)
                SelectionContainer { SkillMarkdown(row.response) }
            }
            val diff = row.artifacts?.compactDiff ?: row.artifacts?.implementationDiff
            if (!diff.isNullOrBlank()) {
                SkillText("Изменения исполнителя", bold = true)
                SkillCode(diff)
            }
        }
    }
}

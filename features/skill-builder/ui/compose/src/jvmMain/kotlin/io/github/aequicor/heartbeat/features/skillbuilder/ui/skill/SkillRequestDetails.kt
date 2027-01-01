package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun RequestContext(state: SkillState, modifier: Modifier = Modifier) {
    val authoringInk = Tokens.current
    val source = state.requestSource()
    val project = state.projects.firstOrNull { it.id == state.current?.project }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestSmallGap)) {
        RequestText(source, weight = FontWeight.Medium, color = authoringInk.RequestSource)
        if (project != null) RequestText(project.name, size = Tokens.RequestCaption,
            color = authoringInk.RequestProject)
    }
}

private fun SkillState.requestSource(): String {
    val environment = activeEnvironment
    val name = if (environment == "baseline") "Исходное окружение" else {
        run?.inputs?.hypotheses?.firstOrNull { it.id == environment }?.name
            ?: current?.hypotheses?.firstOrNull { it.id == environment }?.name
    }
    return when {
        seriesPreparation != null -> "Исследование проекта"
        runningStage == SkillState.Stage.Assistant -> SkillState.Stage.Assistant.label
        name != null && activeRepeat > 0 -> "$name · повтор $activeRepeat"
        runningStage == SkillState.Stage.Generation -> "Генерация гипотез"
        runningStage == SkillState.Stage.Criteria -> "Составление критериев"
        runningStage == SkillState.Stage.Preparation -> "Подготовка эксперимента"
        else -> busy ?: phase?.label ?: current?.name.orEmpty()
    }
}

@Composable
internal fun RequestSelection(
    entries: List<AgentRequest>,
    selected: AgentRequest,
    onSelect: (AgentRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    if (entries.size < 2) return
    val shape = workspaceShapes.rounded(Tokens.RequestControlRadius)
    Column(modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Tokens.RequestTabGap)) {
        entries.forEach { entry ->
            val active = entry == selected
            val background = if (active) authoringInk.RequestTabSurface else authoringInk.Canvas
            val edge = if (active) authoringInk.RequestSelectedOutline else authoringInk.RequestAnswerOutline
            val title = entry.command ?: entry.title.ifBlank { entry.fields.firstOrNull()?.title.orEmpty() }
            RequestText(
                title,
                Modifier.fillMaxWidth().clip(shape).background(background).border(Layout.Stroke, edge, shape)
                    .selectable(active, role = Role.RadioButton, onClick = { onSelect(entry) })
                    .padding(Tokens.RequestOperationInset),
                size = Tokens.RequestBody, weight = if (active) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

@Composable
internal fun SecurityQuestion(request: AgentRequest, state: SkillState, onAction: (SkillAction) -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val command = request.command
    val project = state.projects.firstOrNull { it.id == state.current?.project }
    val directory = request.workingDirectory?.takeUnless { it == project?.path } ?: project?.name
    val shape = workspaceShapes.rounded(Tokens.RequestControlRadius)
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        RequestHeading(when {
            command != null -> "Разрешить выполнение команды?"
            request.readPath != null -> "Разрешить чтение файла?"
            else -> "Разрешить действие?"
        })
        SelectionContainer {
            Column(
                Modifier.fillMaxWidth().background(authoringInk.RequestControlSurface, shape)
                    .border(Layout.Stroke, authoringInk.RequestOperationOutline, shape)
                    .padding(Tokens.RequestOperationInset),
                verticalArrangement = Arrangement.spacedBy(Tokens.RequestOperationGap),
            ) {
                RequestText(command ?: request.readPath ?: request.title, size = Tokens.RequestBody, code = true)
                if (directory != null) RequestText("Рабочая папка: $directory", size = Tokens.RequestCaption,
                    color = authoringInk.RequestProject)
            }
        }
        val hint = when {
            request.allowOnce != null -> "Только для этого запроса в текущей сессии."
            request.approvalOffered -> "Не удалось определить разовое разрешение без смены режима."
            else -> "Движок не предложил разовое разрешение."
        }
        RequestText(hint, color = authoringInk.RequestHint)
        PermissionButtons(request, onAction)
        RequestText("Закрытие панели не возобновит работу", size = Tokens.RequestCaption,
            color = authoringInk.RequestMuted)
    }
}

@Composable
private fun PermissionButtons(request: AgentRequest, onAction: (SkillAction) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.RequestActionGap)) {
        request.options.forEach { (id, label) ->
            RequestButton(label, { onAction(SkillAction.Answer(request, id)) }, Modifier.weight(1f))
        }
        val grant = request.allowOnce
        RequestButton("Разрешить один раз", {
            if (grant != null) onAction(SkillAction.Answer(request, grant))
        }, Modifier.weight(1f), primary = true, enabled = grant != null)
    }
}

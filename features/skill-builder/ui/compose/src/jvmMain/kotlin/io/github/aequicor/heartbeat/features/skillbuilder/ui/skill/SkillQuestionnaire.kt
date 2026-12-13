package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

private const val CancelWeight = 163f
private const val SubmitWeight = 227f
private const val ChangedPromptHeight = 120

@Composable
internal fun Questionnaire(
    request: AgentRequest,
    state: SkillState,
    answers: Map<String, List<String>>,
    onChange: (Map<String, List<String>>) -> Unit,
    onClose: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    val input = state.current
    var editing by remember(request.session, request.id) { mutableStateOf(false) }
    val canChange = input != null && state.step == SkillState.Step.Queue
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        if (editing && canChange) {
            ChangeTask(input, request, { editing = false }, onClose, onAction)
        } else {
            RequestFields(request, answers, onChange)
            QuestionnaireActions(request, answers, {
                onAction(SkillAction.Answer(request, "submit", answers))
            }, { onAction(SkillAction.Answer(request, "decline")) })
            if (canChange) RequestButton("Изменить условия задачи", { editing = true })
        }
    }
}

@Composable
private fun QuestionnaireActions(
    request: AgentRequest,
    answers: Map<String, List<String>>,
    onAnswer: () -> Unit,
    onCancel: () -> Unit,
) {
    val ready = request.fields.all { !it.required || answers[it.id].orEmpty().any(String::isNotBlank) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.RequestActionGap)) {
        if ("decline" in request.options) {
            RequestButton("Отменить запрос", onCancel, Modifier.weight(CancelWeight))
        }
        RequestButton("Ответить", onAnswer, Modifier.weight(SubmitWeight), primary = true,
            enabled = ready && "submit" in request.options)
    }
}

@Composable
private fun ChangeTask(
    input: Experiment,
    request: AgentRequest,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    var prompt by remember(request.session, request.id, input.prompt) { mutableStateOf(input.prompt) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.RequestGap)) {
        RequestHeading("Остановить исполнение и изменить условия?")
        RequestText("Ответ не будет отправлен. Мастер проверит папку и подготовит очередь без запуска.")
        SkillField(prompt, "Новая задача", { prompt = it }, height = ChangedPromptHeight)
        val changed = prompt.isNotBlank() && prompt != input.prompt
        if (changed) RequestText("При смене задачи заново выберите подходящие гипотезы.")
        RequestButton("Вернуться к вопросу", onBack, Modifier.fillMaxWidth())
        RequestButton("Остановить и подготовить очередь", {
            onAction(SkillAction.ChangeConditions(request, prompt))
            onClose()
        }, Modifier.fillMaxWidth(), primary = true, enabled = changed)
    }
}

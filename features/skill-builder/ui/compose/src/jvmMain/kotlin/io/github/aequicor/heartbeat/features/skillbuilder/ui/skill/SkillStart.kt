package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.Composable
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

@Composable
internal fun ConfirmNewRun(onClose: () -> Unit, onAction: (SkillAction) -> Unit) {
    SkillDialog("Новый запуск заменит результаты предыдущего.", onClose) {
        SkillButton("Запустить", {
            onClose()
            onAction(SkillAction.Start)
        }, primary = true)
        SkillButton("Отмена", onClose)
    }
}

internal fun startBlockReason(
    state: SkillState,
    input: Experiment,
    prepareCriteria: Boolean = input.hasThroughHypotheses,
): String? = when {
    state.busy != null -> "Дождитесь завершения текущей работы."
    state.projects.none { it.id == input.project && it.path.isNotBlank() } -> "Откройте папку проекта."
    state.blocked -> "Проверьте состояние рабочей папки."
    input.prompt.isBlank() -> "Заполните задачу во входных параметрах."
    input.rubric.criteria.isEmpty() && !prepareCriteria -> "Составьте критерии перед запуском."
    input.executionVariants.isEmpty() -> "Выберите гипотезу или включите прогон исходного окружения."
    else -> engineBlockReason(state, input)
}

private fun engineBlockReason(state: SkillState, input: Experiment): String? = when {
    input.hasThroughHypotheses && input.generationProfile.engine !in state.engines ->
        "Выберите доступный движок для доработки гипотез."
    input.rubric.criteria.isEmpty() && input.criteriaProfile.engine !in state.engines ->
        "Выберите доступный движок для составления критериев."
    input.engine !in state.engines -> "Выберите доступный движок исполнения."
    input.assessmentProfile.engine !in state.engines -> "Выберите доступный движок оценки."
    else -> null
}

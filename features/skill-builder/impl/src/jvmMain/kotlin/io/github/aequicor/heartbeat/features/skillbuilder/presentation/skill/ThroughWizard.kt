package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AutomaticEdit
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private const val CriteriaPreviewMillis = 1_250L
private const val ResultPreviewMillis = 2_500L

/** Automatic navigation never edits the operator's experiment, replaces a draft or starts another run. */
internal class ThroughWizard(
    private val state: MutableStateFlow<SkillState>,
    private val preview: suspend (Long) -> Unit = { delay(it) },
) {

    fun creatingCriteria() = state.update {
        it.copy(step = it.autoStep(Step.Criteria), runningStage = Stage.Criteria, busy = "Составление критериев")
    }

    suspend fun criteria() {
        state.update {
            val count = it.current?.rubric?.criteria?.size ?: 0
            it.copy(
                step = it.autoStep(Step.Criteria), busy = "Критерии проверки · $count",
                runningStage = Stage.Execution, automaticEdit = null, refinementPrompt = null, phase = null,
            )
        }
        preview(CriteriaPreviewMillis)
    }

    suspend fun compare(result: ExecutionResult, continuing: Boolean) {
        require(result.restored)
        state.update {
            it.copy(
                step = it.autoStep(Step.Comparison), comparedResult = result.id, busy = "Сравнение результатов",
                runningStage = Stage.Assessment, activeEnvironment = result.environment,
                activeRepeat = result.number, activeVariant = result.variant, phase = null,
                liveArtifacts = null, automaticEdit = null, reportImages = null,
            )
        }
        if (continuing) preview(ResultPreviewMillis)
    }

    fun startEdit(parent: Hypothesis, feedback: String) = state.update {
        val title = "Доработка гипотезы · версия ${parent.version}"
        it.copy(
            step = it.autoStep(Step.Hypotheses), runningStage = Stage.Generation, busy = title,
            automaticEdit = AutomaticEdit(parent, feedback), activeVariant = parent, activeEnvironment = parent.id,
            activeRepeat = 0, phase = null, log = listOf(title), activity = listOf(), liveArtifacts = null,
            refinementPrompt = null,
        )
    }

    suspend fun showProposal(next: Hypothesis) {
        state.update {
            val draft = checkNotNull(it.automaticEdit)
            require(draft.parent.id == next.id && next.parentVersion == draft.parent.version)
            it.copy(
                automaticEdit = draft.copy(proposal = next), activeVariant = next,
                busy = "Подготовлена версия ${next.version}",
            )
        }
        preview(ResultPreviewMillis)
    }

    fun queue() = state.update {
        it.copy(
            step = it.autoStep(Step.Queue), runningStage = Stage.Execution, busy = "Проверка окружения",
            automaticEdit = null, refinementPrompt = null, phase = null,
        )
    }
}

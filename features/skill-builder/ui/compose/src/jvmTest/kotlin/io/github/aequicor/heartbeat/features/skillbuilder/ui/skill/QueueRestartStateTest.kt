package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class QueueRestartStateTest {

    private val variant = Hypothesis("Гипотеза A", "Задача", files = mapOf("AGENTS.md" to "a"))
    private val input = Experiment(
        "project", prompt = "Задача", engine = "test", hypotheses = listOf(variant), skipBaseline = true,
        rubric = Rubric(listOf(Criterion(title = "Критерий"))),
    )
    private val stopped = ExecutionResult(
        "slot", variant.id, 1, variant = variant,
        failure = ExecutionResult.Failure(
            ExecutionResult.Failure.Stage.Execute,
            ExecutionResult.Failure.Kind.Cancelled,
            message = "Запуск остановлен.",
        ),
    )
    private val run = ExecutionSnapshot(
        input, "base", results = listOf(stopped), rubric = input.rubric, usesVariantPrompt = true,
    )

    @Test
    fun resumedRepeatShowsLiveExecutorStateInsteadOfThePreviousCancellation() =
        runDesktopComposeUiTest(900, 700) {
            val state = SkillState(
                projects = listOf(SkillState.Project("project", "Проект", "/example")),
                current = input, experiments = listOf(input), step = Step.Queue, run = run,
                busy = "Гипотеза A · Повтор 1", runningStage = Stage.Execution,
                activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
                phase = SkillState.Phase.Execute,
            )
            setContent { HbTheme { ExecutionQueue(state, input, {}, {}) } }

            onNodeWithText("0/1 · ошибок 1").assertDoesNotExist()
            onNodeWithText("Остановлено · Исполнение").assertDoesNotExist()
            onNodeWithText("Исполнение задачи").assertExists()
            onNodeWithText("Остановить").assertExists()

            onNodeWithText("Повтор 1").performClick()
            onNodeWithText("Запуск остановлен.").assertDoesNotExist()
        }

    @Test
    fun preparingRepeatShowsLiveStageInsteadOfAnUnfinishedSavedRow() = runDesktopComposeUiTest(900, 700) {
        val pending = ExecutionResult("slot", variant.id, 1, variant = variant)
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), step = Step.Queue,
            run = run.copy(results = listOf(pending)),
            busy = "Продолжение серии", runningStage = Stage.Execution,
            activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
            phase = SkillState.Phase.Prepare,
        )
        setContent { HbTheme { ExecutionQueue(state, input, {}, {}) } }

        onNodeWithText("Прервано").assertDoesNotExist()
        onNodeWithText("Подготовка окружения").assertExists()
        onNodeWithText("Остановить").assertExists()
    }

    @Test
    fun activeRepeatIsForcedExpanded() = runDesktopComposeUiTest(900, 700) {
        val pending = ExecutionResult("slot", variant.id, 1, variant = variant)
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), step = Step.Queue,
            run = run.copy(results = listOf(pending)),
            busy = "Гипотеза A · Повтор 1", runningStage = Stage.Execution,
            activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
            phase = SkillState.Phase.Prepare,
        )
        setContent { HbTheme { ExecutionQueue(state, input, {}, {}) } }

        onNodeWithText("○   Оценка результатов").assertExists()
        onNodeWithText("Повтор 1").performClick()
        waitForIdle()
        onNodeWithText("○   Оценка результатов").assertExists()
    }

    @Test
    fun unfinishedSavedRepeatDoesNotLookLikeAnEmptyZeroScore() = runDesktopComposeUiTest(900, 700) {
        val pending = ExecutionResult("slot", variant.id, 1, variant = variant)
        setContent { HbTheme { SkillAssessment(pending, listOf("Критерий"), input.rubric) } }

        onNodeWithText("Оценено 0 из 1", substring = true).assertDoesNotExist()
        onNodeWithText("Критерии не оценены: повтор не завершён", substring = true).assertExists()
    }

    @Test
    fun criteriaTableStaysHorizontalWithAssessmentColumn() = runDesktopComposeUiTest(460, 700) {
        val assessed = ExecutionResult(
            "slot", variant.id, 1, variant = variant, restored = true, levels = listOf(3),
            scores = listOf(1.0), weightedScore = 100.0, gate = Gate.Passed,
            evidence = listOf("Ключевой факт проверен."),
        )
        setContent { HbTheme { SkillAssessment(assessed, listOf("Критерий"), input.rubric) } }

        onNodeWithText("Критерий").assertExists()
        onNodeWithText("Оценка").assertExists()
        onNodeWithText("Обоснование").assertExists()
        onNodeWithText("Ключевой факт проверен.").assertExists()
    }
}

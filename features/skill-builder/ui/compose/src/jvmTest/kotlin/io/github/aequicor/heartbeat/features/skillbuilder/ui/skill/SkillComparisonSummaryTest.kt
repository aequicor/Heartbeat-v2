package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class SkillComparisonSummaryTest {

    private val dispatchers = SkillDispatchers(Dispatchers.IO, Dispatchers.Default)
    private val initial = Hypothesis("Первый", "Задача", throughRepeatLimit = 1, files = mapOf("AGENTS.md" to "a"))
    private val second = initial.copy(version = 2, name = "Второй")
    private val input = Experiment(
        "p", prompt = "Задача", hypotheses = listOf(initial), skipBaseline = true,
        rubric = Rubric(listOf(Criterion(title = "Условие"))),
    )
    private val first = ExecutionResult(
        "first", initial.id, 1, evidence = listOf("Проверено"), restored = true, variant = initial,
        verification = ExecutionResult.Verification.Assessed, gate = Gate.Passed,
        scores = listOf(0.5), levels = listOf(2), weightedScore = 50.0,
    )
    private val last = first.copy(
        id = "second", number = 2, variant = second, scores = listOf(1.0), levels = listOf(3), weightedScore = 100.0,
        regressions = listOf("Регрессия"),
    )
    private val run = ExecutionSnapshot(
        input, "project", results = listOf(first, last), rubric = input.rubric, usesOriginalPrompt = true,
    )
    private val state = SkillState(
        current = input, step = SkillState.Step.Comparison, run = run, comparedResult = last.id,
    )

    @Test
    fun automaticSelectionYieldsToAnExplicitChoiceAndNeverAppliesIt() = runDesktopComposeUiTest(1240, 900) {
        var live by mutableStateOf(state.copy(busy = "Сравнение"))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillComparison(live, dispatchers) { actions += it } } }
        onNodeWithContentDescription("Версия 2 · Второй").assertIsSelected()
        onNodeWithText("Лидер среди гипотез", substring = true).assertDoesNotExist()
        live = state
        waitForIdle()
        onNodeWithText("Лидер среди гипотез · Версия 1 · Первый").assertExists()
        onNodeWithContentDescription("Версия 1 · Первый").assertIsSelected()
        onNodeWithContentDescription("Версия 2 · Второй").performClick()
        live = state.copy(run = run.copy(results = listOf(first.copy(response = "saved"), last)))
        waitForIdle()
        onNodeWithContentDescription("Версия 2 · Второй").assertIsSelected()
        onNodeWithText("Показать лидера").performScrollTo().performClick()
        waitForIdle()
        onNodeWithContentDescription("Версия 1 · Первый").assertIsSelected()
        assertTrue(actions.none { it is SkillAction.Apply })
    }

    @Test
    fun interruptedWorkerWithSavedDiffOffersOnlyTheEvaluator() = runDesktopComposeUiTest(760, 760) {
        val pending = ExecutionResult(
            "pending", initial.id, 1, variant = initial,
            artifacts = ExecutionResult.Artifacts(listOf("panel.kt"), "+edit", sha256 = "digest"),
            failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "Нет ответа агента"),
        )
        val stopped = state.copy(run = run.copy(results = listOf(pending)))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillComparison(stopped, dispatchers) { actions += it } } }
        onNodeWithText("Продолжить серию").assertDoesNotExist()
        onNodeWithText("Продолжить оценку").performScrollTo().performClick()
        assertEquals(listOf<SkillAction>(SkillAction.ResumeEvaluation), actions)
    }

    @Test
    fun unfinishedSeriesOffersContinuationInsteadOfAWinner() = runDesktopComposeUiTest(730, 720) {
        val stopped = state.copy(run = run.copy(results = listOf(first)))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillComparison(stopped, dispatchers) { actions += it } } }
        onNodeWithText("Лидер среди гипотез", substring = true).assertDoesNotExist()
        onNodeWithText("Продолжить серию").performScrollTo().performClick()
        assertEquals(1, actions.count { it == SkillAction.ResumeRun })
    }
}

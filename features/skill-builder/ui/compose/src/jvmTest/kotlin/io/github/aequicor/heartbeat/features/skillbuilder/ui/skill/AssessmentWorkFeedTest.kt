package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AssessmentWorkFeedTest {

    @Test
    fun savedEvaluatorWorkShowsPromptReasoningAndOutput() = runDesktopComposeUiTest(900, 900) {
        val input = Experiment("project", prompt = "Задача")
        val events = listOf(
            Activity(
                "prompt:1", "Оценка", "prompt", "Промпт оценщика",
                detail = "Проверь критерии и верни оценки.", status = "done",
            ),
            Activity("reason:1", "Оценка", "reasoning", "Проверяю критерий 1", status = "done"),
            Activity("out:1", "Оценка", "message", """{"rows":[{"criterion":1}]}""", status = "done"),
        )
        val result = ExecutionResult("run", "baseline", 1, restored = true, activity = events)
        val snapshot = ExecutionSnapshot(input, "hash", results = listOf(result), usesOriginalPrompt = true)
        val state = SkillState(
            current = input, experiments = listOf(input), run = snapshot, step = Step.Queue,
        )
        val feed = state.repeatFeed("baseline", 1)
        setContent { HbTheme { ProgressTimeline(feed, {}, feed.initialWorkStage()) } }

        onNodeWithText("Промпт оценщика").assertExists()
        onNodeWithText("Проверь критерии и верни оценки.", substring = true).assertExists()
        onNodeWithText("Оценщик · Размышления").assertExists()
        onNodeWithText("Проверяю критерий 1").assertExists()
        onNodeWithText("criterion", substring = true).assertExists()
    }

    @Test
    fun longReasoningIsCollapsedUntilRequested() = runDesktopComposeUiTest(700, 700) {
        val event = Activity(
            "reasoning:long", "Исполнение", "reasoning", "Длинное размышление. ".repeat(20), status = "done",
        )
        setContent { HbTheme { ProgressEvent(event, false) {} } }

        onNodeWithText("Исполнитель · Размышления").assertExists()
        onNodeWithText("Показать полностью").assertExists()
        onNodeWithText("Показать полностью").performClick()
        onNodeWithText("Свернуть").assertExists()
        onNodeWithText("Показать полностью").assertDoesNotExist()
    }

    @Test
    fun workFeedTabsSplitExecutorAndEvaluatorSessionsAndShowReportDirectly() = runDesktopComposeUiTest(700, 900) {
        val input = Experiment(
            "project", prompt = "Задача",
            rubric = Rubric(listOf(Criterion(title = "Критерий"))),
        )
        val events = listOf(
            Activity("exec:1", "Исполнение", "reasoning", "Планирую изменение", status = "done"),
            Activity("eval:1", "Оценка", "reasoning", "Проверяю критерий", status = "done"),
        )
        val result = ExecutionResult(
            "run", "baseline", 1, restored = true, levels = listOf(3), scores = listOf(0.75),
            weightedScore = 75.0, gate = Gate.Passed, evidence = listOf("Факт проверен."), activity = events,
        )
        val snapshot = ExecutionSnapshot(input, "hash", results = listOf(result), rubric = input.rubric)
        val state = SkillState(
            current = input, experiments = listOf(input), run = snapshot, step = Step.Queue,
        )
        setContent { HbTheme { QueueLog("Повтор 1", "baseline", 1, state, {}, {}, {}) } }

        onNodeWithText("Исполнение").assertExists()
        onNodeWithText("Оценка").assertExists()
        onNodeWithText("Планирую изменение").assertExists()
        onNodeWithText("Проверяю критерий").assertDoesNotExist()

        onNodeWithText("Оценка").performClick()
        onNodeWithText("Проверяю критерий").assertExists()
        onNodeWithText("Планирую изменение").assertDoesNotExist()
        onNodeWithText("Критерий").performScrollTo().assertIsDisplayed()
        onNodeWithText("Обоснование").assertExists()
        onNodeWithText("Факт проверен.").assertExists()
        onNodeWithText("Проверки и оценка").assertDoesNotExist()
    }
}

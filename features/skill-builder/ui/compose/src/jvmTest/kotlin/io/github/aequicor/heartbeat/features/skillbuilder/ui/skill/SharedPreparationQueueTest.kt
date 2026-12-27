package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SharedPreparationQueueTest {

    private val variant = Hypothesis("Гипотеза A", "Задача", files = mapOf("AGENTS.md" to "a"))
    private val input = Experiment(
        "project", prompt = "Задача", engine = "test", hypotheses = listOf(variant), skipBaseline = true,
        rubric = Rubric(listOf(Criterion(title = "Критерий"))), sharedPreparation = true,
    )
    private val done = ExecutionResult(
        "slot", variant.id, 1, response = "Готово", restored = true, variant = variant,
        artifacts = ExecutionResult.Artifacts(),
    )
    private val earlier = ExecutionSnapshot(
        input.copy(sharedPreparation = false), "earlier", results = listOf(done), rubric = input.rubric,
        usesVariantPrompt = true,
    )

    @Test
    fun checkboxEnablesTheSharedSeriesPreparation() = runComposeUiTest {
        var edited by mutableStateOf(input.copy(sharedPreparation = false))

        setContent {
            HbTheme {
                RunSettings(edited) { edited = it }
            }
        }

        assertFalse(edited.sharedPreparation)
        onNode(hasText("Общая подготовка серии") and hasClickAction()).performClick()
        assertTrue(edited.sharedPreparation)
        assertEquals(input.hypotheses, edited.hypotheses)
    }

    @Test
    fun researchRowReplacesTheEarlierSeriesAndOpensTheAgentFeed() = runDesktopComposeUiTest(900, 700) {
        val state = SkillState(
            current = input, step = SkillState.Step.Queue, run = earlier,
            busy = "Исследование проекта перед серией", runningStage = SkillState.Stage.Preparation,
            seriesStarting = true,
            seriesPreparation = SkillState.SeriesPreparation("Задача\n\nComplete project discovery once"),
            activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
        )
        var logs = 0
        setContent { HbTheme { ExecutionQueue(state, input, {}, {}, { logs++ }) } }

        onNodeWithText("Исследование проекта").assertExists()
        onNodeWithText("В работе").assertExists()
        onNodeWithText("1/1").assertDoesNotExist()
        onNodeWithText("○   Оценка результатов").assertDoesNotExist()
        onNodeWithText("Общая подготовка серии").assertDoesNotExist()
        onNodeWithText("Повтор 1").assertExists()
        onNodeWithText("В очереди").assertExists()
        onNodeWithText("Остановить").assertExists()

        onNodeWithText("Работа агента").performClick()
        assertEquals(1, logs)
    }

    @Test
    fun startingSeriesHidesTheEarlierResultsBeforeTheResearchBegins() = runDesktopComposeUiTest(900, 700) {
        val saved = earlier.copy(preparation = SharedPreparation("## Source\npanel.kt", 1_000))
        val starting = SkillState(
            current = input, step = SkillState.Step.Queue, run = saved, busy = "Проверка окружения",
            runningStage = SkillState.Stage.Execution, seriesStarting = true,
            activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
        )
        var resumed by mutableStateOf(false)
        setContent {
            HbTheme {
                ExecutionQueue(
                    if (resumed) starting.copy(seriesStarting = false, seriesRunning = true) else starting,
                    input, {}, {},
                )
            }
        }

        onNodeWithText("1/1").assertDoesNotExist()
        onNodeWithText("Общая подготовка серии").assertDoesNotExist()
        onNodeWithText("Повтор 1").assertExists()
        onNodeWithText("В очереди").assertExists()
        onNodeWithText("Остановить").assertExists()

        // A resumed series is the one on screen: its saved results stay.
        resumed = true
        onNodeWithText("Открыть отчёт").assertExists()
        onNodeWithText("Общая подготовка серии").assertExists()
    }

    @Test
    fun agentWorkDuringTheStartShowsTheLiveFeedAndNotTheEarlierLog() = runDesktopComposeUiTest(900, 700) {
        val starting = SkillState(
            current = input, step = SkillState.Step.Queue, run = earlier, busy = "Проверка окружения",
            runningStage = SkillState.Stage.Execution, seriesStarting = true,
            activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
        )
        setContent { HbTheme { AgentWorkDialog(starting, {}, {}, {}) } }

        onNodeWithText("Работа агента").assertExists()
        onNodeWithText("Гипотеза A · Повтор 1").assertDoesNotExist()
    }

    @Test
    fun startedSeriesShowsTheSharedPreparationAndItsNotes() = runDesktopComposeUiTest(900, 700) {
        val series = earlier.copy(
            inputs = input, id = "current",
            preparation = SharedPreparation(
                "## Source\npanel.kt", 291_607, tooling = "Search inside features/fintech.",
            ),
            results = listOf(),
        )
        val state = SkillState(
            current = input, step = SkillState.Step.Queue, run = series, seriesRunning = true,
            busy = "Гипотеза A · Повтор 1", runningStage = SkillState.Stage.Execution,
            activeEnvironment = variant.id, activeRepeat = 1, activeVariant = variant,
            phase = SkillState.Phase.Prepare,
        )
        setContent { HbTheme { ExecutionQueue(state, input, {}, {}) } }

        onNodeWithText("Общая подготовка серии").assertExists()
        onNodeWithText("4 мин 51 с · один раз для всех исполнителей серии").assertExists()
        onNodeWithText("Исследование проекта").assertDoesNotExist()

        onNodeWithText("Заметки").performClick()
        onNodeWithText("Исследование проекта").assertExists()
        // The guidance is shown on its own, ahead of the long notes.
        onNodeWithText("Рекомендации по инструментам").assertExists()
        onNodeWithText("Search inside features/fintech.").assertExists()
        onNodeWithText("## Source", substring = true).assertExists()
    }
}

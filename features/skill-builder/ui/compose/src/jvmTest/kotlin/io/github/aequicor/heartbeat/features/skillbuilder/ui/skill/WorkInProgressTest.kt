package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class WorkInProgressTest {

    private val dispatchers = testSkillDispatchers()
    private val hypothesis = Hypothesis("Гипотеза A", "Задача", files = mapOf("AGENTS.md" to "a"))
    private val input = Experiment(
        "project", prompt = "Задача", engine = "test", hypotheses = listOf(hypothesis), skipBaseline = true,
        rubric = Rubric(listOf(Criterion(title = "Критерий"))),
    )
    private val state = SkillState(
        projects = listOf(SkillState.Project("project", "Проект", "/example")),
        current = input, experiments = listOf(input), engines = mapOf("test" to "Тестовый движок"),
    )
    private val result = ExecutionResult(
        "first", hypothesis.id, 1, evidence = listOf("Проверено"), restored = true, variant = hypothesis,
        verification = ExecutionResult.Verification.Assessed, gate = Gate.Passed,
        scores = listOf(1.0), levels = listOf(3), weightedScore = 100.0,
    )

    @Test
    fun versionsMenuAndQuickLaunchAddressTheSavedCard() = runDesktopComposeUiTest(1050, 760) {
        val actions = mutableListOf<SkillAction>()
        val selected = hypothesis.copy(version = 2, parentVersion = 1)
        val editing = input.copy(
            hypotheses = listOf(selected),
            versionHistory = mapOf(selected.id to listOf(hypothesis)),
        )
        val visible = state.copy(step = Step.Hypotheses, current = editing, experiments = listOf(editing))
        setContent { HbTheme { SkillScreen(visible, dispatchers) { actions += it } } }
        onNodeWithText("Версия 2").performScrollTo().performClick()
        onNodeWithText("v1 · Гипотеза A").performClick()
        assertEquals(SkillAction.SelectVersion(selected.id, 1), actions.last())
        onNodeWithText("▶  Запустить").performClick()
        assertEquals(SkillAction.RunVersion(selected.id, 2), actions.last())
        onNodeWithText("Применить").performClick()
        assertEquals(SkillAction.PreviewVersion(selected.id, 2), actions.last())
    }

    @Test
    fun criteriaWarningShowsTheEntireCountAndSupportsCancel() = runDesktopComposeUiTest(1050, 760) {
        val actions = mutableListOf<SkillAction>()
        val run = ExecutionSnapshot(input, "project", results = listOf(result))
        val visible = state.copy(
            step = Step.Criteria, run = run, earlierRuns = listOf(run.copy(id = "older")),
            pendingCriteria = input.copy(rubric = Rubric()),
        )
        setContent { HbTheme { SkillScreen(visible, dispatchers) { actions += it } } }
        onNodeWithText("Будет удалено исполнений: 2.", substring = true).assertExists()
        onNodeWithText("Отмена").performClick()
        assertEquals(SkillAction.ConfirmCriteria(false), actions.last())
    }

    @Test
    fun comparisonCanReopenAnEarlierReport() = runDesktopComposeUiTest(1050, 760) {
        val previous = ExecutionSnapshot(
            input, "project", results = listOf(result), rubric = input.rubric, usesOriginalPrompt = true,
        )
        val latest = previous.copy(id = "new", results = listOf(result.copy(id = "latest")))
        val visible = state.copy(step = Step.Comparison, run = latest, earlierRuns = listOf(previous))
        setContent { HbTheme { SkillScreen(visible, dispatchers) {} } }
        onNodeWithText("Серия 2 из 2").performClick()
        onNodeWithText("Серия 1 · Гипотеза A v1 · исполнений: 1").performClick()
        onNodeWithText("Серия 1 из 2").assertExists()
    }

    @Test
    fun tabsAndInputsStayAvailableWhileWorkRuns() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val busy = state.copy(step = Step.Inputs, busy = "Исполнение · Гипотеза A")
        setContent { HbTheme { SkillScreen(busy, dispatchers) { actions += it } } }

        onNodeWithText("Исходный промпт").assertExists()
        onNodeWithContentDescription("Гипотезы").performClick()
        waitForIdle()
        onNodeWithContentDescription("Критерии").performClick()
        waitForIdle()
        assertEquals(
            listOf(SkillAction.Navigate(Step.Hypotheses), SkillAction.Navigate(Step.Criteria)),
            actions.take(2),
        )
    }

    @Test
    fun hypothesesSectionRemainsVisibleWhileWorkRuns() = runDesktopComposeUiTest(1240, 900) {
        val busy = state.copy(step = Step.Hypotheses, busy = "Исполнение · Гипотеза A")
        setContent { HbTheme { SkillScreen(busy, dispatchers) {} } }

        onNodeWithText("Гипотеза A").assertExists()
        onNodeWithText("Агент готовит изменения…").assertDoesNotExist()
    }

    @Test
    fun comparisonStartsHypothesisAgentWhileWorkRuns() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val snapshot = ExecutionSnapshot(
            input, "project", results = listOf(result), rubric = input.rubric, usesOriginalPrompt = true,
        )
        val busy = state.copy(
            step = Step.Comparison, run = snapshot, comparedResult = result.id, busy = "Исполнение · Гипотеза A",
        )
        setContent { HbTheme { SkillComparison(busy, dispatchers) { actions += it } } }

        onNodeWithText("✦  Доработать с агентом").performScrollTo().performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.RefineResult(result.id, automatic = true)), actions)
    }

    @Test
    fun criteriaStayEditableWhileWorkRuns() = runDesktopComposeUiTest(1240, 900) {
        val busy = state.copy(step = Step.Criteria, busy = "Исполнение · Гипотеза A")
        setContent { HbTheme { SkillScreen(busy, dispatchers) {} } }

        onNodeWithContentDescription("Изменить критерий").assertExists()
        onNodeWithText("＋  Добавить критерий").performScrollTo().assertIsEnabled()
    }

    @Test
    fun inputsDoNotGenerateHypothesesWhileWorkRuns() = runDesktopComposeUiTest(1000, 800) {
        val task = input.copy(hypotheses = listOf(), rubric = Rubric())
        val busy = state.copy(current = task, experiments = listOf(task), step = Step.Inputs, busy = "Работа")
        setContent { HbTheme { SkillScreen(busy, dispatchers) {} } }

        onNodeWithText("Сформировать гипотезы").assertIsNotEnabled()
    }

    @Test
    fun newProcessIsBlockedWhileWorkRuns() {
        assertEquals("Дождитесь завершения текущей работы.", startBlockReason(state.copy(busy = "Работа"), input))
        assertNull(startBlockReason(state, input))
    }

    @Test
    fun allTabsRemainAvailableWhileSeriesRuns() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val snapshot = ExecutionSnapshot(
            input, "project", results = listOf(result), rubric = input.rubric, usesOriginalPrompt = true,
        )
        val running = state.copy(
            step = Step.Queue, run = snapshot, seriesRunning = true, busy = "Исполнение · Гипотеза A",
        )
        setContent { HbTheme { SkillScreen(running, dispatchers) { actions += it } } }

        listOf(
            "Параметры" to Step.Inputs,
            "Гипотезы" to Step.Hypotheses,
            "Критерии" to Step.Criteria,
            "Сравнение" to Step.Comparison,
        ).forEach { (label, step) ->
            onNodeWithContentDescription(label).assertIsEnabled().performClick()
            waitForIdle()
            assertEquals(SkillAction.Navigate(step), actions.last())
        }
    }

    @Test
    fun parametersHypothesesAndCriteriaAreVisibleWhileSeriesRuns() = runDesktopComposeUiTest(1240, 900) {
        val current = mutableStateOf(state.copy(
            step = Step.Inputs, seriesRunning = true, busy = "Исполнение · Гипотеза A",
        ))
        setContent { HbTheme { SkillScreen(current.value, dispatchers) {} } }

        onNodeWithText("Исходный промпт").assertExists()
        runOnIdle { current.value = current.value.copy(step = Step.Hypotheses, reviewingDrafts = true) }
        onNodeWithText("Гипотезы для следующего запуска").assertExists()
        onNodeWithText("Гипотеза A").assertExists()
        runOnIdle { current.value = current.value.copy(step = Step.Criteria, reviewingDrafts = false) }
        onNodeWithText("Критерий").assertExists()
    }

    @Test
    fun refinedNextRunHypothesisShowsDescriptionChangeFromPreviousVersion() = runDesktopComposeUiTest(1240, 900) {
        val previous = hypothesis.copy(prompt = "Старый промпт", description = "Старое описание")
        val refined = previous.copy(description = "Новое описание")
        val running = input.copy(hypotheses = listOf(previous))
        val next = input.copy(hypotheses = listOf(refined))
        val snapshot = ExecutionSnapshot(running, "project", rubric = input.rubric, usesOriginalPrompt = true)
        val view = state.copy(
            current = next, experiments = listOf(next), run = snapshot, step = Step.Hypotheses,
            reviewingDrafts = true, seriesRunning = true, busy = "Исполнение · Гипотеза A",
        )
        setContent { HbTheme { SkillScreen(view, dispatchers) {} } }

        onNodeWithText("Скрыть изменения · 1").assertExists()
        onAllNodesWithText("Описание").assertCountEquals(2)
        onNodeWithText("Исходный промпт").assertDoesNotExist()
    }

    @Test
    fun agentConfigButtonIsClickableWhileWorkRuns() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val busy = state.copy(step = Step.Queue, busy = "Исполнение · Гипотеза A")
        setContent { HbTheme { SkillScreen(busy, dispatchers) { actions += it } } }

        onNodeWithContentDescription(
            "Параметры агентов · Исполнение · Тестовый движок · Авто · Авто",
        ).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.OpenSettings), actions)
    }

    @Test
    fun evaluatorProfileIsVisibleDuringEvaluation() = runDesktopComposeUiTest(1240, 900) {
        val assessor = EngineProfile("test", "assess-model", mode = "yolo")
        val configured = input.withAssessment(assessor)
        val choices = mapOf(
            Stage.Assessment to SkillState.Choices(
                assessor, mapOf("assess-model" to "Assess"), mapOf(), mapOf("yolo" to "YOLO"),
                listOf(), null, true,
            ),
        )
        val evaluating = state.copy(
            current = configured, experiments = listOf(configured), step = Step.Queue, busy = "Оценка · Повтор 1",
            phase = SkillState.Phase.Evaluate, choices = choices,
        )
        setContent { HbTheme { SkillScreen(evaluating, dispatchers) {} } }

        onNodeWithContentDescription(
            "Параметры агентов · Оценка · Тестовый движок · Assess · Авто",
        ).assertExists()
    }

    @Test
    fun draftProposalShowsApprovalPanelWithoutChangingDraft() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val draft = Hypothesis(
            "Гипотеза A", "Старый промпт", description = "Старое описание",
            files = mapOf("AGENTS.md" to "Old rules"),
            conversation = listOf(
                Hypothesis.Exchange(
                    "сделай новее", "Новое описание",
                    activity = listOf(
                        ExecutionResult.Activity(
                            "reason:1", "Обсуждение гипотезы", "reasoning", "Сверяю пункты гипотезы",
                        ),
                    ),
                ),
            ),
        )
        val proposal = draft.copy(
            prompt = "Updated", description = "Новое описание", files = mapOf("AGENTS.md" to "New rules"),
        )
        val edited = input.copy(
            drafts = input.drafts + (draft.id to draft),
            proposals = input.proposals + (draft.id to proposal),
        )
        val view = state.copy(
            current = edited, experiments = listOf(edited), step = Step.Hypotheses, reviewEditor = draft,
        )
        setContent { HbTheme { SkillScreen(view, dispatchers) { actions += it } } }

        onNodeWithText("Предложение агента").assertExists()
        onNodeWithText("Применить к черновику").assertExists()
        onNodeWithText("Отклонить").assertExists()
        onNodeWithText("сделай новее").assertExists()
        onNodeWithText("Агент гипотез · Размышления").assertExists()
        onNodeWithText("Сверяю пункты гипотезы").assertExists()
        onNodeWithText("Применить к черновику").performClick()
        waitForIdle()
        assertEquals(SkillAction.ApproveDraftProposal(edited.id, draft.id), actions.last())
        onNodeWithText("Отклонить").performClick()
        waitForIdle()
        assertEquals(SkillAction.RejectDraftProposal(edited.id, draft.id), actions.last())
    }

    @Test
    fun blockedInterruptedAssessmentOffersContinuation() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val pending = ExecutionResult(
            "interrupted", hypothesis.id, 1, failure = ExecutionResult.Failure(
                ExecutionResult.Failure.Stage.Evaluate, ExecutionResult.Failure.Kind.Cancelled, "Остановлено",
            ),
            artifacts = ExecutionResult.Artifacts(listOf("source.kt"), "+edit", sha256 = "hash"),
            assessmentReady = true,
        )
        val snapshot = ExecutionSnapshot(input, "project", results = listOf(pending), rubric = input.rubric)
        val blocked = state.copy(
            step = Step.Queue, run = snapshot, blocked = true, retainedPatchHash = null,
        )
        setContent { HbTheme { SkillScreen(blocked, dispatchers) { actions += it } } }

        onNodeWithText("Продолжить исполнение").performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.ResumeEvaluation), actions)
    }

    @Test
    fun agentSettingsAreReadOnlyWhileWorkRuns() = runDesktopComposeUiTest(1240, 900) {
        val assessor = EngineProfile("test", "assess-model", mode = "yolo")
        val configured = input.withAssessment(assessor)
        val choices = mapOf(
            Stage.Assessment to SkillState.Choices(
                assessor, mapOf("assess-model" to "Assess"), mapOf(), mapOf("yolo" to "YOLO"),
                listOf(), null, true,
            ),
        )
        val viewing = state.copy(
            current = configured, experiments = listOf(configured), step = Step.Queue, busy = "Оценка · Повтор 1",
            phase = SkillState.Phase.Evaluate, settingsOpen = true, settingsReadOnly = true, choices = choices,
        )
        setContent { HbTheme { SkillScreen(viewing, dispatchers) {} } }

        onNodeWithText("Идёт работа: параметры агентов доступны только для просмотра.").assertExists()
        onNodeWithText("Закрыть").assertExists()
        onNodeWithText("Сохранить").assertIsNotEnabled()
    }

    @Test
    fun preparationDialogListsCandidatePathsAndForwardsConfirmation() = runDesktopComposeUiTest(1240, 900) {
        val actions = mutableListOf<SkillAction>()
        val awaiting = state.copy(
            preparation = SkillState.Preparation(input.id, listOf("build", "tmp"), setOf("build", "tmp")),
        )
        setContent { HbTheme { SkillScreen(awaiting, dispatchers) { actions += it } } }

        onNodeWithText("Подготовка эксперимента").assertExists()
        onNodeWithText("build").assertExists()
        onNodeWithText("tmp").performClick()
        assertEquals(SkillAction.TogglePreparationPath("tmp"), actions.last())
        onNodeWithText("Запустить эксперимент").performClick()
        assertEquals(SkillAction.ConfirmPreparation, actions.last())
        onNodeWithText("Отмена").performClick()
        assertEquals(SkillAction.CancelPreparation, actions.last())
    }
}

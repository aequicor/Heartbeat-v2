package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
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
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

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
    fun selectionAndDisclosureRemainIndependent() = runDesktopComposeUiTest(1050, 760) {
        val second = Hypothesis("Проверка", "Задача", selected = false)
        val current = mutableStateOf(input.copy(hypotheses = listOf(hypothesis, second)))
        setContent {
            HbTheme {
                HbDesktopFocusIndication {
                    SkillScreen(state.copy(current = current.value, step = Step.Hypotheses), dispatchers) {
                        if (it is SkillAction.Edit) current.value = it.value
                    }
                }
            }
        }
        onNodeWithText("1 из 2").assertExists()
        onNodeWithText("Развернуть все").performClick()
        onNodeWithText("1 из 2").assertExists()
        onNodeWithContentDescription("Выбрать все").performClick()
        onNodeWithText("2 из 2").assertExists()
        onNodeWithText("Свернуть все").performClick()
        onNodeWithText("2 из 2").assertExists()
        onNodeWithContentDescription("Снять выбор").performClick()
        onNodeWithText("0 из 2").assertExists()
        onNodeWithText("Развернуть все").performClick()
        val directory = System.getenv("HEARTBEAT_CRITERIA_CAPTURE_DIR") ?: return@runDesktopComposeUiTest
        Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
            checkNotNull(image.encodeToData()).use { File(directory, "hypotheses.png").writeBytes(it.bytes) }
        }
    }

    @Test
    fun repeatColumnSwitchesSavedEvidence() = runDesktopComposeUiTest(1180, 1080) {
        val plan = input.copy(repeats = 2)
        val other = result.copy(id = "second", number = 2, evidence = listOf("Другая проверка"))
        val snapshot = ExecutionSnapshot(plan, "hash", rubric = plan.rubric, results = listOf(result, other))
        val visible = state.copy(current = plan, run = snapshot, step = Step.Comparison)
        setContent { HbTheme { HbDesktopFocusIndication { SkillScreen(visible, dispatchers) {} } } }
        onNodeWithContentDescription("Гипотеза A · v1 · Повтор 1").performClick()
        onNodeWithText("Проверено").assertExists()
        onNodeWithContentDescription("Гипотеза A · v1 · Повтор 2").performClick().assertIsSelected()
        onNodeWithText("Другая проверка").assertExists()
        onNodeWithText("Проверено").assertDoesNotExist()
        onNodeWithText("Отчёт").performScrollTo()
        val directory = System.getenv("HEARTBEAT_CRITERIA_CAPTURE_DIR") ?: return@runDesktopComposeUiTest
        Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
            checkNotNull(image.encodeToData()).use { File(directory, "comparison.png").writeBytes(it.bytes) }
        }
    }

    @Test
    fun stickyPathCentersTheBeginningOfALongFile() = runDesktopComposeUiTest(1050, 800) {
        val lines = (1..90).joinToString("\n") { "+line $it" }
        val artifacts = ExecutionResult.Artifacts(
            changedFiles = listOf("Main.kt"), implementationDiff = "--- a/Main.kt\n+++ b/Main.kt\n$lines",
            configurationBefore = mapOf("AGENTS.md" to "old"),
        )
        val row = result.copy(artifacts = artifacts)
        val snapshot = ExecutionSnapshot(input, "hash", rubric = input.rubric, results = listOf(row))
        val visible = state.copy(run = snapshot, step = Step.Comparison)
        setContent { HbTheme { SkillComparison(visible, dispatchers) {} } }
        val list = onNode(hasScrollToIndexAction())
        list.performScrollToIndex(35)
        val path = onNodeWithText("Main.kt")
        val pinned = path.fetchSemanticsNode().boundsInRoot.top
        path.performClick()
        waitForIdle()
        val viewport = list.fetchSemanticsNode().boundsInRoot
        val centered = path.fetchSemanticsNode().boundsInRoot.top
        assertTrue(pinned < viewport.center.y && centered >= viewport.center.y)
        list.performScrollToIndex(35)
        onNodeWithText("Изменения").performClick()
        waitForIdle()
        assertTrue(onNodeWithText("AGENTS.md").fetchSemanticsNode().boundsInRoot.top >= viewport.center.y)
    }

    @Test
    fun foldedMenuRemainsAvailableOnNarrowScreens() = runDesktopComposeUiTest(440, 720) {
        val actions = mutableListOf<SkillAction>()
        val visible = state.copy(step = Step.Hypotheses)
        setContent { HbTheme { SkillScreen(visible, dispatchers) { actions += it } } }
        onNodeWithText("Свернуть все").performClick()
        onNodeWithText("AGENTS.md").assertDoesNotExist()
        onNodeWithContentDescription("Действия").performClick()
        onNodeWithText("Клонировать").assertExists()
        onNodeWithText("Удалить").performClick()
        onNodeWithText("Отмена").performClick()
        onNodeWithText("К критериям").performClick()
        assertEquals(SkillAction.Navigate(Step.Criteria), actions.last())
    }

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
        onNodeWithText("Добавить критерий").assertIsEnabled()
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
        onNodeWithText("К исполнению").assertExists()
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

        onNodeWithText("Свернуть все").assertExists()
        onNodeWithText("Описание").assertExists()
        onNodeWithText("Старое описание", substring = true).assertExists()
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
        onNodeWithTag("message-exchange-0-agent").performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(850)
        onNodeWithTag("toggle-work-exchange-0-agent").performClick()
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

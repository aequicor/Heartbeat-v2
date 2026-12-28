package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationPlan
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
class VerificationSettingsTest {

    private val dispatchers = testSkillDispatchers()
    private val variant = Hypothesis("Проверка", "Устаревший текст")
    private val input = Experiment(
        project = "project", engine = "test", prompt = "Исходное задание", hypotheses = listOf(variant),
        rubric = Rubric(listOf(Criterion(title = "Один заголовок"))),
        verificationPlan = VerificationPlan(
            build = "./gradlew assemble",
            counterexample = VerificationPlan.Case(prompt = "Старое условие"),
        ),
    )
    private val state = SkillState(
        projects = listOf(SkillState.Project("project", "Проект", "/example")),
        current = input, engines = mapOf("test" to "Тестовый движок"),
    )

    @Test
    fun resizingKeepsTaskAndSettingsAboveAgentInstructions() = runDesktopComposeUiTest(1200, 850) {
        val width = mutableIntStateOf(1160)
        setContent {
            HbTheme {
                Box(Modifier.width(width.intValue.dp).background(HbSkillBuilder.Canvas)) {
                    SkillInputs(input, dispatchers, {}, busy = false)
                }
            }
        }
        val task = onNodeWithContentDescription("Что должен сделать агент?")
        task.performTextReplacement("Проверить экран выбора языка")
        for (size in listOf(1160, 460, 1160)) {
            runOnIdle { width.value = size }
            waitForIdle()
            task.assertTextEquals("Проверить экран выбора языка")
            val prompt = task.fetchSemanticsNode().boundsInRoot
            val count = onNodeWithText("Гипотез за раз").fetchSemanticsNode().boundsInRoot
            if (size == 460) assertTrue(count.top > prompt.bottom) else assertTrue(count.left > prompt.right)
            onNodeWithText("Инструкции агентам").assertExists()
            val dir = System.getenv("HEARTBEAT_CRITERIA_CAPTURE_DIR") ?: continue
            Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { data ->
                    File(dir, "inputs-$size.png").writeBytes(data.bytes)
                }
            }
        }
    }

    @Test
    fun parametersShowSeriesSettingsAndInstructionsForFourRoles() = runDesktopComposeUiTest(440, 760) {
        setContent {
            HbTheme { SkillInputs(input, dispatchers, onAction = {}, busy = false) }
        }
        onNodeWithText("Исходный промпт").assertExists()
        onNodeWithText("Ожидаемый результат").assertExists()
        onNodeWithText("Настроить команды вручную").assertDoesNotExist()
        onNodeWithText("Свои проверки", substring = true).assertDoesNotExist()
        onNodeWithText("Проверка результата · автоматически", substring = true).assertDoesNotExist()
        onNodeWithContentDescription("./gradlew assemble").assertDoesNotExist()
        onNodeWithContentDescription("Когда правило применять нельзя").assertDoesNotExist()
        onNodeWithText("Исполнение").assertDoesNotExist()
        onNodeWithText("Задача").assertDoesNotExist()
        onNodeWithText("Расширенные настройки").assertDoesNotExist()
        onNodeWithText("Инструкции агентам").assertExists()
        onNodeWithText("Критериев от агента").assertExists()
        onNodeWithText("Гипотез за раз").assertExists()
        val stages = listOf("01" to "Гипотезы", "02" to "Критерии", "03" to "Оценка", "04" to "Подготовка")
        for ((number, label) in stages) {
            onNode(hasText(number) and hasText(label) and hasClickAction()).performScrollTo().performClick()
            if (label == "Гипотезы") {
                for (part in listOf("Системный промпт", "Промпт генерации", "Промпт сквозной доработки")) {
                    onNodeWithText(part).assertExists()
                    onNodeWithContentDescription(part).assertExists()
                }
            } else {
                onNodeWithContentDescription("Промпт · $label").assertExists()
            }
        }
    }

    @Test
    fun advancedThroughSettingsKeepTheLimitAndOrdinaryRepeatsSeparate() = runDesktopComposeUiTest(440, 760) {
        val changes = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillInputs(input, dispatchers, { changes += it }, busy = false) } }
        val checkbox = onNodeWithText("Сквозные гипотезы")
        val limit = onNodeWithContentDescription("Лимит сквозных повторов")
        checkbox.performScrollTo().assertIsOn()
        limit.performScrollTo().assertTextEquals("2")
        limit.performTextReplacement("20")
        limit.assertTextEquals("10")
        limit.performTextReplacement("0")
        limit.assertTextEquals("1")
        limit.performTextReplacement("4")
        checkbox.performScrollTo().performClick()
        checkbox.assertIsOff()
        limit.assertDoesNotExist()
        checkbox.performClick()
        limit.assertTextEquals("4")
        val saved = (changes.last() as SkillAction.Edit).value
        assertEquals(4, saved.defaultThroughRepeatLimit)
        assertEquals(input.repeats, saved.repeats)
    }

    @Test
    fun parametersGenerateOrReopenHypothesesWithoutStartingTheExperiment() = runDesktopComposeUiTest(1000, 760) {
        val actions = mutableListOf<SkillAction>()
        val current = mutableStateOf(input.copy(hypotheses = listOf(), rubric = Rubric()))
        setContent { HbTheme { SkillInputs(current.value, dispatchers, { actions += it }, busy = false) } }
        onNodeWithText("Дополнительные инструкции · необязательно").assertExists()
        onNodeWithText("Примеры · необязательно").assertDoesNotExist()
        onNodeWithText("Повторов").assertExists()
        onNodeWithText("Запустить эксперимент").assertDoesNotExist()
        onNodeWithText("Сформировать гипотезы").performClick()
        runOnIdle { current.value = input.copy(revision = 1) }
        onNodeWithText("К гипотезам").performClick()
        waitForIdle()
        assertEquals(listOf(SkillAction.Generate(), SkillAction.Navigate(SkillState.Step.Hypotheses)), actions)
    }

    @Test
    fun fullGenerationBatchStillAllowsAppendingAndReopeningHypotheses() = runDesktopComposeUiTest(1000, 840) {
        val actions = mutableListOf<SkillAction>()
        val first = variant.copy(generatedByAgent = true)
        val generated = input.copy(limit = 1).withGeneratedHypotheses(listOf(first))
        val current = mutableStateOf(generated)
        val busy = mutableStateOf(false)
        setContent { HbTheme { SkillInputs(current.value, dispatchers, { actions += it }, busy = busy.value) } }

        waitForIdle()
        onNodeWithContentDescription("Гипотез за раз").assertTextEquals("1")
        val append = onNode(hasText("Дополнить гипотезы") and hasClickAction())
        // Bring the control clear of the fixed footer before clicking in shorter windows.
        onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp() }
        waitForIdle()
        append.performScrollTo()
        waitForIdle()
        append.assertIsDisplayed().assertIsEnabled().performClick()
        runOnIdle {
            assertEquals(listOf<SkillAction>(SkillAction.Generate()), actions.toList())
            busy.value = true
        }
        append.assertIsNotEnabled()
        runOnIdle {
            val second = Hypothesis("Вторая", input.prompt, generatedByAgent = true)
            current.value = generated.copy(revision = 1).withGeneratedHypotheses(listOf(first, second))
            busy.value = false
        }
        append.assertIsEnabled()
        onNodeWithText("К гипотезам").performClick()
        waitForIdle()
        assertEquals(listOf(SkillAction.Generate(), SkillAction.Navigate(SkillState.Step.Hypotheses)), actions)
    }

    @Test
    fun hypothesesButtonRegeneratesAfterAssistantChangesExpectedTextOrPng() = runDesktopComposeUiTest(1000, 840) {
        val actions = mutableListOf<SkillAction>()
        val generated = input.withGeneratedHypotheses(listOf(variant.copy(generatedByAgent = true)))
        val current = mutableStateOf(generated)
        setContent { HbTheme { SkillInputs(current.value, dispatchers, { actions += it }, busy = false) } }
        val next = onNodeWithText("К гипотезам")
        val replace = onNodeWithText("Заменить гипотезы")
        val navigate = SkillAction.Navigate(SkillState.Step.Hypotheses)
        val saved = generated.copy(revision = 1, expected = "Сумма строк совпадает с итогом")
        runOnIdle { current.value = saved }
        onNodeWithContentDescription("Как проверить, что задача выполнена?").assertTextEquals(saved.expected)
        replace.performClick()
        onNodeWithText("Отмена").performClick()
        runOnIdle { assertTrue(actions.isEmpty()) }
        replace.performClick()
        onNodeWithText("Заменить").performClick()
        runOnIdle { assertEquals(listOf<SkillAction>(SkillAction.Regenerate), actions) }

        val byTotal = Hypothesis("Суммы", saved.prompt, generatedByAgent = true)
        val refreshed = saved.copy(revision = 2).withGeneratedHypotheses(listOf(byTotal))
        runOnIdle { current.value = refreshed }
        next.performClick()
        runOnIdle { assertEquals(navigate, actions.last()) }

        val image = PromptAttachment(
            name = "эталон.png", mimeType = "image/png", managedPath = "skill-builder/gold.png",
        )
        val withImage = refreshed.copy(revision = 3, expectedDetails = Experiment.Details(files = listOf(image)))
        runOnIdle { current.value = withImage }
        onNodeWithContentDescription("Изменить вложение эталон.png").assertExists()
        replace.performClick()
        onNodeWithText("Заменить").performClick()
        val byImage = Hypothesis("Эталон", input.prompt, generatedByAgent = true)
        runOnIdle { current.value = withImage.copy(revision = 4).withGeneratedHypotheses(listOf(byImage)) }
        next.performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.Regenerate, navigate, SkillAction.Regenerate, navigate), actions)
    }

    @Test
    fun criteriaWaitForAnExplicitRequestAndStopBeforeExecution() = runDesktopComposeUiTest(900, 700) {
        val actions = mutableListOf<SkillAction>()
        val task = input.copy(rubric = Rubric())
        val current = mutableStateOf(state.copy(current = task, step = SkillState.Step.Hypotheses))
        setContent { HbTheme { SkillScreen(current.value, dispatchers) { actions += it } } }
        onNodeWithText("Составить критерии").performClick()
        runOnIdle { current.value = current.value.copy(step = SkillState.Step.Criteria) }
        onNodeWithText("Критериев пока нет").assertExists()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.GenerateCriteria()), actions)
        onNodeWithText("Составить критерии").performClick()
        runOnIdle { current.value = current.value.copy(current = input) }
        onNodeWithText("К исполнению").performClick()
        waitForIdle()
        assertEquals(
            listOf(
                SkillAction.GenerateCriteria(),
                SkillAction.GenerateCriteria(),
                SkillAction.Navigate(SkillState.Step.Queue),
            ),
            actions,
        )
    }

    @Test
    fun reopenedExperimentOffersTheAssessmentActionFromInputsAndQueue() = runDesktopComposeUiTest(900, 700) {
        val failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "Нет ответа агента")
        val row = ExecutionResult(
            "interrupted", "baseline", 1, failure = failure,
            artifacts = ExecutionResult.Artifacts(listOf("source.kt"), "+edit", sha256 = "hash"),
        )
        val run = ExecutionSnapshot(
            input, "base", results = listOf(row), rubric = input.rubric, usesOriginalPrompt = true,
        )
        val current = mutableStateOf(state.copy(run = run))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillScreen(current.value, dispatchers) { actions += it } } }
        onNodeWithText("Продолжить оценку").performClick()
        runOnIdle { current.value = current.value.copy(step = SkillState.Step.Queue) }
        onNodeWithText("Продолжить оценку").performClick()
        assertEquals(listOf<SkillAction>(SkillAction.ResumeEvaluation, SkillAction.ResumeEvaluation), actions)
    }

    @Test
    fun firstRunDoesNotAskAboutLegacyChecks() = runDesktopComposeUiTest(900, 680) {
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme { ExecutionQueue(state, input, { actions += it }, {}) }
        }
        onNode(hasText("Запустить") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.Start), actions)
        onNodeWithText("Запуск с проверками").assertDoesNotExist()
        onNodeWithText("./gradlew assemble").assertDoesNotExist()
    }

    @Test
    fun existingRunConfirmsThatEarlierResultsRemainAvailable() = runDesktopComposeUiTest(900, 680) {
        val actions = mutableListOf<SkillAction>()
        val saved = state.copy(run = ExecutionSnapshot(input, "snapshot"))
        setContent {
            HbTheme { ExecutionQueue(saved, input, { actions += it }, {}) }
        }
        onNode(hasText("Запустить") and hasClickAction()).performClick()
        onNodeWithText("Начать новую серию? Предыдущие результаты останутся в истории.").assertExists()
        onNodeWithText("./gradlew assemble").assertDoesNotExist()
        onNode(hasText("Отмена") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(), actions)
    }

    @Test
    fun confirmedPromptCanOnlyBeRefinedWithTheAgent() = runDesktopComposeUiTest(940, 760) {
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme { Hypotheses(state, input, dispatchers) { actions += it } }
        }
        onNodeWithText("Промпт").assertDoesNotExist()
        onNodeWithText("Исходный промпт").assertExists()
        onNodeWithContentDescription("Доработать гипотезу").performClick()
        onNodeWithContentDescription("Что ещё изменить?").assertExists()
        onNodeWithText("Редактировать").assertDoesNotExist()
        onNodeWithContentDescription("Название").assertDoesNotExist()
        assertEquals(0, actions.filterIsInstance<SkillAction.Commit>().size)
        assertEquals("Исходное задание", input.prompt)
    }

    @Test
    fun savedAndLiveFeedsFollowThePromptModeFrozenAtLaunch() {
        val legacy = input.copy(templates = input.prompts.with(PromptStage.Execution, "Старый шаблон · \${run.prompt}"))
        val row = ExecutionResult("execution", variant.id, number = 1, restored = true)
        val snapshot = ExecutionSnapshot(legacy, "snapshot", results = listOf(row))
        val old = state.copy(run = snapshot).repeatFeed(variant.id, row.number)
        val current = state.copy(run = snapshot.copy(usesOriginalPrompt = true)).repeatFeed(variant.id, row.number)
        assertEquals("Старый шаблон · Устаревший текст", old.task)
        assertEquals(input.prompt, current.task)
        val updated = snapshot.copy(usesVariantPrompt = true)
        val live = state.copy(
            run = updated.copy(results = listOf()), runningStage = SkillState.Stage.Execution,
            activeVariant = variant, activeEnvironment = variant.id, activeRepeat = 1, busy = "Запуск",
        )
        assertEquals(variant.prompt, live.currentFeed().task)
        assertEquals(variant.prompt, live.repeatFeed(variant.id, 1).task)
        assertEquals(variant.prompt, state.copy(run = updated).repeatFeed(variant.id, 1).task)
    }
}

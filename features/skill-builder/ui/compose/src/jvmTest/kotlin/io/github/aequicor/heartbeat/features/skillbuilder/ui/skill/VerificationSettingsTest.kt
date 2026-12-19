package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationPlan
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class VerificationSettingsTest {

    private val dispatchers = SkillDispatchers(Dispatchers.IO, Dispatchers.Default)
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
    fun parametersOnlyOfferInstructionsForThreeRoles() = runDesktopComposeUiTest(440, 760) {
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
        onNodeWithText("04").assertDoesNotExist()

        onNodeWithText("Инструкции агентам").assertDoesNotExist()
        onNodeWithText("Лимит гипотез").assertDoesNotExist()
        onNodeWithText("Расширенные настройки").performScrollTo().performClick()
        onNodeWithText("Лимит гипотез").assertExists()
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
        val advanced = onNodeWithText("Расширенные настройки")
        checkbox.assertDoesNotExist()
        advanced.performScrollTo().performClick()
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
        advanced.performScrollTo().performClick()
        advanced.performScrollTo().performClick()
        limit.assertTextEquals("4")
        val saved = (changes.last() as SkillAction.Edit).value
        assertEquals(4, saved.defaultThroughRepeatLimit)
        assertEquals(input.repeats, saved.repeats)
    }

    @Test
    fun parametersGenerateOrReopenHypothesesWithoutStartingTheExperiment() = runDesktopComposeUiTest(1000, 760) {
        val actions = mutableListOf<SkillAction>()
        val current = mutableStateOf(input.copy(hypotheses = emptyList(), rubric = Rubric()))
        setContent { HbTheme { SkillInputs(current.value, dispatchers, { actions += it }, busy = false) } }
        onNodeWithText("Примеры · необязательно").assertExists()
        onNodeWithText("Повторов").assertDoesNotExist()
        onNodeWithText("Запустить эксперимент").assertDoesNotExist()
        onNodeWithText("Сформировать гипотезы").performClick()
        runOnIdle { current.value = input.copy(revision = 1) }
        onNodeWithText("К гипотезам").performClick()
        waitForIdle()
        assertEquals(listOf(SkillAction.Generate(), SkillAction.Navigate(SkillState.Step.Hypotheses)), actions)
        onNodeWithText("Расширенные настройки").performScrollTo().performClick()
        onNodeWithText("Повторов").assertExists()
        onNodeWithText("Расширенные настройки").performScrollTo().performClick()
        onNodeWithText("Повторов").assertDoesNotExist()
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
        onNodeWithText("К исполнению  →").performClick()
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
    fun existingRunStillRequiresConfirmationBeforeReplacement() = runDesktopComposeUiTest(900, 680) {
        val actions = mutableListOf<SkillAction>()
        val saved = state.copy(run = ExecutionSnapshot(input, "snapshot"))
        setContent {
            HbTheme { ExecutionQueue(saved, input, { actions += it }, {}) }
        }
        onNode(hasText("Запустить") and hasClickAction()).performClick()
        onNodeWithText("Новый запуск заменит результаты предыдущего.").assertExists()
        onNodeWithText("./gradlew assemble").assertDoesNotExist()
        onNode(hasText("Отмена") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(), actions)
    }

    @Test
    fun editorKeepsAndChangesTheHypothesisPrompt() = runDesktopComposeUiTest(940, 760) {
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme { Hypotheses(state, input, dispatchers) { actions += it } }
        }
        onNodeWithText("Промпт").assertExists()
        onNodeWithText("Исходный промпт").assertExists()
        onNodeWithContentDescription("Доработать гипотезу").performClick()
        onNodeWithContentDescription("Что ещё изменить?").assertExists()
        onNodeWithText("Редактировать").performClick()
        onNodeWithContentDescription("Название").assertExists()
        onAllNodesWithText("Сквозная гипотеза").assertCountEquals(2)
        onNode(hasText(variant.prompt) and hasSetTextAction())
            .performTextReplacement("Уточнение задачи")
        onNodeWithText("Сохранить").performClick()
        waitForIdle()
        assertEquals("Уточнение задачи", actions.filterIsInstance<SkillAction.Commit>().single().value.prompt)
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

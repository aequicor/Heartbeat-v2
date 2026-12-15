package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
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
            HbTheme { SkillInputs(input, dispatchers, onAction = {}) }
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
        for ((number, label) in listOf("01" to "Гипотезы", "02" to "Критерии", "03" to "Оценка")) {
            onNode(hasText(number) and hasText(label) and hasClickAction()).performScrollTo().performClick()
            onNodeWithContentDescription("Промпт · $label").assertExists()
        }
    }

    @Test
    fun automaticLaunchDoesNotRequireOpeningSettings() = runDesktopComposeUiTest(1000, 760) {
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillInputs(input, dispatchers, { actions += it }) } }
        onNodeWithText("Примеры · необязательно").assertExists()
        onNodeWithText("Повторов").assertDoesNotExist()
        onNodeWithText("Запустить эксперимент").performClick()
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.RunExperiment), actions)
        onNodeWithText("Расширенные настройки").performScrollTo().performClick()
        onNodeWithText("Повторов").assertExists()
        onNodeWithText("Расширенные настройки").performScrollTo().performClick()
        onNodeWithText("Повторов").assertDoesNotExist()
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
    fun editingLegacyHypothesisShowsOnlyConfigurationChanges() = runDesktopComposeUiTest(940, 760) {
        setContent {
            HbTheme { Hypotheses(state, input, dispatchers) {} }
        }
        onNodeWithText("Промпт").assertDoesNotExist()
        onNodeWithText("Исходный промпт").assertDoesNotExist()
        onNodeWithContentDescription("Доработать гипотезу").performClick()
        onNodeWithContentDescription("Название").assertExists()
        onNodeWithContentDescription("Новый промпт").assertDoesNotExist()
        onNodeWithText(variant.prompt).assertDoesNotExist()
        // The editor and its underlying card both retain the through setting.
        onAllNodesWithText("Сквозная гипотеза").assertCountEquals(2)
    }

    @Test
    fun oldRunsKeepTheActualRequestWhileNewRunsShowTheOriginalTask() {
        val legacy = input.copy(templates = input.prompts.with(PromptStage.Execution, "Старый шаблон · \${run.prompt}"))
        val row = ExecutionResult("execution", variant.id, number = 1, restored = true)
        val snapshot = ExecutionSnapshot(legacy, "snapshot", results = listOf(row))
        val old = state.copy(run = snapshot).repeatFeed(variant.id, row.number)
        val current = state.copy(run = snapshot.copy(usesOriginalPrompt = true)).repeatFeed(variant.id, row.number)
        assertEquals("Старый шаблон · Устаревший текст", old.task)
        assertEquals(input.prompt, current.task)
    }
}

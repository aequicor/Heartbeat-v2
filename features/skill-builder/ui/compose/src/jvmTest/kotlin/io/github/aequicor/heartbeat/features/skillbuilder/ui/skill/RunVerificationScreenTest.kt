package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RunVerificationScreenTest {

    private val dispatchers = testSkillDispatchers()
    private val variant = Hypothesis("Анализ", "Задача", files = mapOf("AGENTS.md" to "Guidance"))
    private val input = Experiment(
        "p", prompt = variant.prompt, hypotheses = listOf(variant), skipBaseline = true,
        rubric = Rubric(listOf(Criterion(title = "Результат"))),
    )
    private val failure = ExecutionResult.Failure(
        stage = ExecutionResult.Failure.Stage.Execute,
        message = "Доставка ответа не подтверждена. Запуск остановлен.",
        hint = "Проверьте доступ к рабочей папке.",
        technical = "Session closed",
    )
    private val interrupted = ExecutionResult("run", variant.id, 1, failure = failure)
    private val run = ExecutionSnapshot(input, "hash", results = listOf(interrupted), rubric = input.rubric)
    private val state = SkillState(
        current = input, experiments = listOf(input), run = run, step = SkillState.Step.Queue, failure = failure,
    )

    @Test
    fun queueRetainsDiagnosticsAfterLostPermissionDelivery() = runDesktopComposeUiTest(1280, 980) {
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillScreen(state, dispatchers) { actions += it } } }
        onNodeWithText("Технические детали").performClick()
        onNodeWithText(failure.technical).assertIsDisplayed()
        onNodeWithText("Открыть запрос").assertDoesNotExist()
        assertTrue(actions.isEmpty())
    }

    @Test
    fun interruptedComparisonDoesNotOfferASecondPermissionDecision() = runDesktopComposeUiTest(1360, 1500) {
        val stopped = state.copy(step = SkillState.Step.Comparison)
        setContent { HbTheme { SkillScreen(stopped, dispatchers) {} } }
        onNodeWithText("Разрешить один раз").assertDoesNotExist()
        onNodeWithText("Проверка не завершена · Исполнение").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun restoredRepeatDistinguishesMissingLevelsFromFailure() = runDesktopComposeUiTest(980, 840) {
        val rubric = Rubric(listOf(
            Criterion(title = "Компонент зарегистрирован", levels = List(5) { "" }),
            Criterion(title = "Соответствие образцу"),
        ))
        val through = variant.copy(throughRepeatLimit = 2)
        val task = input.copy(hypotheses = listOf(through), rubric = rubric)
        val row = ExecutionResult(
            "result", through.id, 1, restored = true, variant = through, scores = listOf(0.75, null),
            levels = listOf(4, null), evidence = listOf("Запись найдена", "Нет снимка"),
            verification = ExecutionResult.Verification.Assessed,
            activity = listOf(ExecutionResult.Activity("1", "Оценка", "tool", "Ошибка · thinking", status = "failed")),
        )
        val series = ExecutionSnapshot(task, "hash", results = listOf(row), rubric = rubric, usesVariantPrompt = true)
        val partial = SkillState(current = task, run = series, step = SkillState.Step.Queue)
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(partial, task, {}, {}) } } }
        onNodeWithText("Оценено 1 из 2").assertIsDisplayed()
        onNodeWithText("Повтор 1").performClick()
        onNodeWithText("Оценено 1 из 2 · Почему?").performScrollTo().performClick()
        onNodeWithText("2. Соответствие образцу").assertExists()
        onNodeWithText("Нет снимка").assertExists()
        onNodeWithText("Восстановление").performScrollTo().assertIsDisplayed()
        onNodeWithText("Оценено 1 из 2 · Почему?").performScrollTo().performClick()
        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithText("Ошибка · thinking").assertDoesNotExist()
        onNodeWithText("Оценка").performClick()
        onNodeWithText("не хватает оценки по критерию № 2", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("0,75", substring = true).assertExists()
        onNodeWithText("Нет снимка").assertExists()
    }

    @Test
    fun compilerFailureShowsZeroAndPreventsApplyingTheVariant() = runDesktopComposeUiTest(1240, 880) {
        val rejected = interrupted.copy(
            failure = null, verification = ExecutionResult.Verification.CompileFailed,
            restored = true, gate = Gate.Failed, scores = listOf(0.0), levels = listOf(null), weightedScore = 0.0,
            evidence = listOf("Compilation error"),
        )
        val comparison = state.copy(
            step = SkillState.Step.Comparison, failure = null, run = run.copy(results = listOf(rejected)),
        )
        setContent { HbTheme { SkillScreen(comparison, dispatchers) {} } }
        onNodeWithText("Ошибка сборки · 0%").performScrollTo().assertIsDisplayed()
        onNodeWithText("Применить").assertIsNotEnabled()
    }

    @Test
    fun incompleteReportWarnsButStillAllowsApplyingSavedConfiguration() = runDesktopComposeUiTest(1240, 880) {
        val artifacts = ExecutionResult.Artifacts(
            changedFiles = listOf("source.kt"),
            configurationBefore = mapOf("AGENTS.md" to "Guidance"),
            omittedFiles = true,
        )
        val warned = interrupted.copy(
            failure = null,
            variant = variant,
            restored = true,
            gate = Gate.Failed,
            scores = listOf(0.0),
            levels = listOf(null),
            weightedScore = 0.0,
            evidence = listOf("Проверено частично"),
            verification = ExecutionResult.Verification.Assessed,
            artifacts = artifacts,
        )
        val comparison = state.copy(
            step = SkillState.Step.Comparison,
            failure = null,
            run = run.copy(results = listOf(warned)),
        )
        setContent { HbTheme { SkillScreen(comparison, dispatchers) {} } }
        onNodeWithText("В отчёт попала только часть изменений", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("Применить").assertIsEnabled()
    }
}

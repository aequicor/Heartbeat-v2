package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class RunVerificationScreenTest {

    private val dispatchers = SkillDispatchers(Dispatchers.IO, Dispatchers.Default)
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
}

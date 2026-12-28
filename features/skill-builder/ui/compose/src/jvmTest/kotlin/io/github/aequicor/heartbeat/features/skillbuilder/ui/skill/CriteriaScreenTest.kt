package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

/**
 * E2E экрана «Критерии»: добавление, вес, число уровней, допуск и удаление.
 * Действия применяются так же, как их применяет Store, поэтому сценарий проверяет
 * реальные переходы интерфейса, а не отдельные composable-функции.
 */
@OptIn(ExperimentalTestApi::class)
class CriteriaScreenTest {

    @Test
    fun generationOwnsTheWorkAreaUntilItStops() = runDesktopComposeUiTest(800, 580) {
        val input = Experiment("project", prompt = "task", rubric = Rubric(listOf(Criterion(title = "Логика"))))
        var state by mutableStateOf(
            SkillState(current = input, busy = "Составление критериев", runningStage = SkillState.Stage.Criteria),
        )
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { SkillCriteria(state, input, { actions += it }) } }

        onNodeWithText("Составление критериев").assertIsDisplayed()
        onNodeWithText("Логика").assertDoesNotExist()
        onNodeWithText("Составить заново").assertDoesNotExist()
        onNodeWithText("Остановить").performClick()
        runOnIdle {
            assertEquals(listOf<SkillAction>(SkillAction.Stop), actions)
            state = SkillState(current = input)
        }
        onNodeWithText("Логика").assertIsDisplayed()
        onNodeWithText("Составить заново").assertIsEnabled()
    }

    @Test
    fun manualAdditionAndReplacementRemainAvailableAtLimit() = runDesktopComposeUiTest(900, 600) {
        val input = Experiment(
            "project", prompt = "task", criteriaLimit = 1,
            rubric = Rubric(List(8) { Criterion(title = "Проверка $it") }),
        )
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                SkillCriteria(SkillState(current = input), input, { actions += it })
            }
        }
        onNodeWithText("Добавить критерий", substring = true).assertIsEnabled().assertIsDisplayed().performClick()
        onNodeWithContentDescription("Название критерия").assertIsDisplayed().performTextInput("Свой критерий")
        waitForIdle()
        onNodeWithContentDescription("Название критерия").assertTextEquals("Свой критерий")
        onNodeWithText("Сохранить").performScrollTo().assertIsDisplayed()
        waitForIdle()
        onNodeWithText("Сохранить").performClick()
        waitForIdle()
        assertEquals("Свой критерий", (actions.single() as SkillAction.Rubric.Add).draft.title)
        onNodeWithText("Дополнить критерии", substring = true).assertDoesNotExist()
        onNodeWithText("Составить заново").assertIsDisplayed().performClick()
        onNodeWithText("Отмена").performClick()
        waitForIdle()
        assertEquals(1, actions.size)
        onNodeWithText("Составить заново").performClick()
        onNodeWithText("Заменить критерии").performClick()
        waitForIdle()
        assertEquals(SkillAction.GenerateCriteria(append = false), actions.last())
        assertEquals(2, actions.size)
    }

    @Test
    fun floatingActionsAdaptToAvailableWidth() {
        for (width in listOf(440, 960)) {
            runDesktopComposeUiTest(width, 640) {
                val input = Experiment(
                    "project", prompt = "task", criteriaLimit = 1,
                    rubric = Rubric(List(6) { Criterion(title = "Критерий ${it + 1}") }),
                )
                setContent {
                    HbTheme {
                        Box(Modifier.fillMaxSize().background(HbSkillBuilder.Canvas)) {
                            SkillCriteria(SkillState(current = input), input, {})
                        }
                    }
                }
                val bounds = listOf("Назад", "Добавить критерий", "Составить заново", "К исполнению").map {
                    onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                }
                bounds.forEachIndexed { index, box ->
                    assertTrue(box.left >= 0 && box.right <= width && box.bottom <= 640)
                    assertTrue(bounds.take(index).none { it.overlaps(box) })
                }
                assertEquals(width == 440, bounds[1].bottom <= bounds[0].top)
                val directory = System.getenv("HEARTBEAT_CRITERIA_CAPTURE_DIR") ?: return@runDesktopComposeUiTest
                Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                    checkNotNull(image.encodeToData()).use { data ->
                        File(directory, "criteria-$width.png").writeBytes(data.bytes)
                    }
                }
            }
        }
    }

    @Test
    fun addCriterionWeightLevelsGateAndDelete() = runComposeUiTest {
        var experiment by mutableStateOf(Experiment("project", prompt = "task"))

        fun apply(action: SkillAction) {
            when (action) {
                is SkillAction.Rubric.Add -> {
                    val draft = action.draft
                    experiment = experiment.copy(
                        rubric = Rubric(
                            criteria = listOf(
                                Criterion(
                                    title = draft.title,
                                    description = draft.description,
                                    levels = draft.levels,
                                    weight = draft.weight,
                                    gate = draft.gate,
                                ),
                            ),
                            version = experiment.rubric.version + 1,
                        ),
                    )
                }
                is SkillAction.Rubric.Update -> {
                    val draft = action.draft
                    experiment = experiment.copy(
                        rubric = experiment.rubric.copy(
                            criteria = experiment.rubric.criteria.map {
                                if (it.id == action.id) it.copy(
                                    title = draft.title,
                                    description = draft.description,
                                    levels = draft.levels,
                                    weight = draft.weight,
                                    gate = draft.gate,
                                ) else {
                                    it
                                }
                            },
                            version = experiment.rubric.version + 1,
                        ),
                    )
                }
                is SkillAction.Rubric.SetWeight -> experiment = experiment.copy(
                    rubric = experiment.rubric.copy(
                        criteria = experiment.rubric.criteria.map {
                            if (it.id == action.id) it.copy(weight = action.weight) else it
                        },
                        version = experiment.rubric.version + 1,
                    ),
                )
                is SkillAction.Rubric.Remove -> experiment = experiment.copy(
                    rubric = experiment.rubric.copy(
                        criteria = experiment.rubric.criteria.filterNot { it.id == action.id },
                        version = experiment.rubric.version + 1,
                    ),
                )
                else -> Unit
            }
        }

        setContent {
            HbTheme {
                SkillCriteria(
                    state = SkillState(current = experiment),
                    input = experiment,
                    onAction = ::apply,
                )
            }
        }

        onNodeWithText("Критериев пока нет").assertIsDisplayed()
        onNodeWithText("Добавить критерий", substring = true).performClick()
        onNodeWithContentDescription("Название критерия").performScrollTo().performTextInput("Соответствие задаче")
        onNodeWithContentDescription("Что проверяет критерий").performScrollTo()
            .performTextInput("Результат соответствует исходному запросу")
        onAllNodesWithContentDescription("Что означает уровень")[0].performScrollTo()
            .performTextInput("Ключевые требования не выполнены")
        onAllNodesWithContentDescription("Что означает уровень")[1].performScrollTo()
            .performTextInput("Основная задача решена частично")
        onAllNodesWithContentDescription("Что означает уровень")[2].performScrollTo()
            .performTextInput("Все требования выполнены")
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("Соответствие задаче").assertIsDisplayed()
        onNodeWithText("Все требования выполнены").assertIsDisplayed()
        onNodeWithText("Обычная").performClick()
        onNodeWithText("×2").performScrollTo().performClick()
        onNodeWithText("Готово").performClick()
        waitForIdle()
        onNodeWithText("Высокая").assertIsDisplayed()

        onNodeWithContentDescription("Изменить критерий").performScrollTo().performClick()
        onNodeWithContentDescription("Название критерия").performTextClearance()
        onNodeWithContentDescription("Название критерия").performTextInput("Соответствие запросу")
        onNodeWithContentDescription("Уровней: 5").performScrollTo().performClick()
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Соответствие запросу").assertIsDisplayed()
        onNodeWithText("0,25").assertIsDisplayed()

        onNodeWithContentDescription("Изменить критерий").performScrollTo().performClick()
        onNodeWithContentDescription("Обязательный критерий").performScrollTo().performClick()
        onNodeWithText("Сохранить").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Обязательный").assertIsDisplayed()
        onNodeWithText("↑ Минимум для допуска").performScrollTo().assertIsDisplayed()

        onNodeWithContentDescription("Удалить критерий").performScrollTo().performClick()
        onNodeWithText("Удалить").performClick()
        waitForIdle()
        onNodeWithText("Критериев пока нет").assertIsDisplayed()
    }
}

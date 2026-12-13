package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test

/**
 * E2E экрана «Критерии»: добавление, вес, число уровней, допуск и удаление.
 * Действия применяются так же, как их применяет Store, поэтому сценарий проверяет
 * реальные переходы интерфейса, а не отдельные composable-функции.
 */
@OptIn(ExperimentalTestApi::class)
class CriteriaScreenTest {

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

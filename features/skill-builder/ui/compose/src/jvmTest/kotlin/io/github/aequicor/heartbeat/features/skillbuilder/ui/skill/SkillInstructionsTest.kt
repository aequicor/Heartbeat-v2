package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SkillInstructionsTest {

    private val dispatchers = testSkillDispatchers()
    private val hint = "Пожелания и уточнения: что вы хотите видеть в результате?"
    private val segments = listOf("Гипотезы", "Критерии", "Подготовка", "Оценка")
    private val input = Experiment("project", prompt = "Исходное задание", hypotheses = listOf())

    private fun List<SkillAction>.instructions(): AgentInstructions =
        (last() as SkillAction.Edit).value.instructions

    @Test
    fun typingEditsOnlyTheSelectedAgentAndSurvivesSwitching() = runDesktopComposeUiTest(1000, 760) {
        val actions = mutableListOf<SkillAction>()
        val current = mutableStateOf(input)
        setContent { HbTheme { SkillInputs(current.value, dispatchers, { actions += it }, busy = false) } }

        onNodeWithText("Дополнительные инструкции · необязательно").assertExists()
        onNodeWithText("Примеры · необязательно").assertDoesNotExist()
        onAllNodesWithText("Примеры").assertCountEquals(0)
        onAllNodes(isSelectable()).assertCountEquals(segments.size)
        segments.forEach { onNodeWithText(it).assertExists() }
        onNodeWithText("Гипотезы").assertIsSelected()
        val receiver = "Текст получит только агент «%s». " +
            "Исполнитель получит промпт своей версии задачи и исходные вложения."
        onNodeWithText(receiver.format(Locale.ROOT, "Гипотезы")).assertExists()

        val field = onNodeWithContentDescription(hint)
        field.performTextInput("Изучи архитектуру")
        assertEquals(AgentInstructions(hypotheses = "Изучи архитектуру"), actions.instructions())

        onNodeWithText("Оценка").performClick()
        onNodeWithText("Оценка").assertIsSelected()
        onNodeWithText("Гипотезы").assertIsNotSelected()
        field.performTextInput("Проверь сборку")
        assertEquals(
            AgentInstructions(hypotheses = "Изучи архитектуру", evaluation = "Проверь сборку"),
            actions.instructions(),
        )
        onNodeWithText(receiver.format(Locale.ROOT, "Оценка")).assertExists()

        onNodeWithText("Гипотезы").performClick()
        field.assertTextEquals("Изучи архитектуру")
        onNodeWithText("Оценка").performClick()
        field.assertTextEquals("Проверь сборку")
    }

    @Test
    fun arrowsMoveTheSelectionAndAlwaysKeepOneSegment() = runDesktopComposeUiTest(1000, 760) {
        val actions = mutableListOf<SkillAction>()
        val current = mutableStateOf(input)
        setContent { HbTheme { SkillInputs(current.value, dispatchers, { actions += it }, busy = false) } }

        onNodeWithText("Гипотезы").performClick().requestFocus()
        onNodeWithText("Гипотезы").performKeyInput { pressKey(Key.DirectionRight) }
        onNodeWithText("Критерии").assertIsSelected()
        onNodeWithText("Гипотезы").assertIsNotSelected()
        onAllNodes(isSelectable() and isSelected()).assertCountEquals(1)

        onNodeWithText("Критерии").performKeyInput { pressKey(Key.DirectionLeft) }
        onNodeWithText("Гипотезы").assertIsSelected()
        // The first segment is the limit: the choice cannot leave the control.
        onNodeWithText("Гипотезы").performKeyInput { pressKey(Key.DirectionLeft) }
        onNodeWithText("Гипотезы").assertIsSelected()
        onAllNodes(isSelectable() and isSelected()).assertCountEquals(1)
        // Choosing a segment is not an edit of the experiment.
        assertTrue(actions.isEmpty())
    }
}

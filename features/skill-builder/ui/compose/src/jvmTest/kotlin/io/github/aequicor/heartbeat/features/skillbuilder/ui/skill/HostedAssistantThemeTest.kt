package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ru.aequicor.uikit.workspace.AuthoringLayout

@OptIn(ExperimentalTestApi::class)
class HostedAssistantThemeTest {
    @Test
    fun changingThemeKeepsConversationAndDraftAndUsesReadableRoles() = runDesktopComposeUiTest(940, 840) {
        val experiment = Experiment("project", prompt = "Задача", engine = "test")
        val chat = SkillState.AssistantChat(
            messages = listOf(SkillState.AssistantMessage(id = "reply", text = "Ответ")),
        )
        val state = SkillState(current = experiment, assistantOpen = true, assistant = chat)
        val dispatchers = testSkillDispatchers()
        val actions = mutableListOf<SkillAction>()
        var appearance by mutableStateOf(HbAppearance.Light)
        var ink = Color.Unspecified
        var canvas = Color.Unspecified
        var action = Color.Unspecified
        var onAction = Color.Unspecified
        setContent {
            HbTheme(appearance = appearance) {
                val colors = AuthoringLayout.current
                SideEffect {
                    ink = colors.Ink
                    canvas = colors.Canvas
                    action = colors.Action
                    onAction = colors.OnAction
                }
                AssistantLayout(state, dispatchers, { actions += it }, {}) {}
            }
        }
        onNodeWithText("Ответ").assertExists()
        onNodeWithContentDescription("Сообщение агенту").performTextInput("Черновик")
        runOnIdle {
            assertTrue(contrast(ink, canvas) >= 4.5)
            assertTrue(contrast(onAction, action) >= 4.5)
            appearance = HbAppearance.Dark
        }
        onNodeWithText("Ответ").assertExists()
        runOnIdle {
            assertTrue(contrast(ink, canvas) >= 4.5)
            assertTrue(contrast(onAction, action) >= 4.5)
        }
        onNodeWithContentDescription("Сообщение агенту").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.Assistant.Send(experiment.id, "Черновик")), actions)
        runOnIdle { appearance = HbAppearance.Light }
        onNodeWithText("Ответ").assertExists()
        assertEquals(1, actions.size)
    }
}

private fun contrast(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

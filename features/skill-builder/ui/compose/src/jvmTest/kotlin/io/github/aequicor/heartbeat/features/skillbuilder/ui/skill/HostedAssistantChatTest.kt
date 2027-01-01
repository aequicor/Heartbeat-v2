package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class HostedAssistantChatTest {
    @Test
    fun sendsOnceToTheSelectedExperiment() = runDesktopComposeUiTest(900, 700) {
        val experiment = Experiment("project", prompt = "Задача", engine = "test")
        val state = SkillState(current = experiment, assistantOpen = true)
        val actions = mutableListOf<SkillAction>()
        val dispatchers = testSkillDispatchers()
        setContent { HbTheme { AssistantLayout(state, dispatchers, { actions += it }, {}) {} } }
        onNodeWithTag("chat-input").performTextInput("Проверь результат")
        onNodeWithTag("chat-input").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(listOf<SkillAction>(SkillAction.Assistant.Send(experiment.id, "Проверь результат")), actions)
    }
}

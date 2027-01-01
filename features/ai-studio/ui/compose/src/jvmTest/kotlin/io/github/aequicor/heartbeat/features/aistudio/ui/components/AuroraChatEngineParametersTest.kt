package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AgentSettings
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Choice
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Selection
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
internal class AuroraChatEngineParametersTest {

    @Test
    fun emptyTouchMenuAcceptsEscapeWithoutAnExtraTap() = runDesktopComposeUiTest(360, 640) {
        val actions = mutableListOf<AiStudioAction>()
        val picker = ChatEnginePickerState(step = ChatEnginePickerState.Step.Engine)
        setContent {
            HbTheme {
                AuroraChatEngineParameters(picker, null, touch = true, onAction = { actions += it })
            }
        }
        onNodeWithText("Нет настроенных движков").assertIsDisplayed()
        onNodeWithContentDescription("Назад").assertIsFocused().performKeyInput { pressKey(Key.Escape) }
        runOnIdle { assertEquals(listOf<AiStudioAction>(AiStudioAction.EnginePicker.Dismiss), actions) }
    }

    @Test
    fun loadingAReplacementListRestoresNavigationToTheNewItems() = runDesktopComposeUiTest(480, 640) {
        val engine = Choice("engine", "Engine")
        val model = Choice("fast", "Быстрая")
        val actions = mutableListOf<AiStudioAction>()
        val picker = mutableStateOf(
            ChatEnginePickerState(engine = engine, step = ChatEnginePickerState.Step.Model, models = listOf(model)),
        )
        setContent {
            HbTheme {
                AuroraChatEngineParameters(picker.value, null, touch = true, onAction = { actions += it })
            }
        }
        val back = onNodeWithContentDescription("Назад")
        back.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        onNodeWithContentDescription("Быстрая").assertIsFocused()
        runOnIdle { picker.value = picker.value.copy(loading = true, models = null) }
        back.assertIsFocused()
        runOnIdle {
            picker.value = picker.value.copy(loading = false, models = listOf(Choice("new", "Новая")))
        }
        back.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        onNodeWithContentDescription("Новая").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(listOf<AiStudioAction>(AiStudioAction.EnginePicker.Model("new")), actions) }
    }

    @Test
    fun groupedModelsSendTheSelectedRouteId() = runDesktopComposeUiTest(800, 600) {
        val engine = Choice("dsh", "DeepSeek Harness")
        val first = Choice("""["account","flash"]""", "Flash", "Account")
        val second = Choice("""["gateway","flash"]""", "Flash", "Gateway")
        val actions = mutableListOf<AiStudioAction>()
        val picker = ChatEnginePickerState(
            engine = engine, step = ChatEnginePickerState.Step.Model, models = listOf(first, second),
            model = first, confirmed = Selection(engine, first, null),
        )
        setContent {
            HbTheme {
                AuroraChatEngineParameters(picker, null, touch = false, onAction = { actions += it })
            }
        }
        onNodeWithContentDescription("Модель, Account · Flash").assertIsDisplayed()
        onNodeWithText("Account").assertIsDisplayed()
        onNodeWithText("Gateway").assertIsDisplayed()
        onNodeWithContentDescription("Gateway · Flash").performClick()
        runOnIdle { assertEquals(AiStudioAction.EnginePicker.Model(second.id), actions.single()) }
    }

    @Test
    fun headerKeepsTheSavedSelectionWhenAgentSettingsArrive() = runDesktopComposeUiTest(800, 600) {
        val settings = mutableStateOf<AgentSettings?>(null)
        val configuration = Selection(
            Choice("codex", "Codex"), Choice("saved-model", "Saved model"), Choice("high", "High"),
        )
        setContent {
            HbTheme {
                AuroraChatEngineParameters(
                    picker = null, configuration = configuration, touch = false, onAction = {},
                    agentSettings = settings.value,
                )
            }
        }
        val model = onNodeWithContentDescription("Модель, Saved model")
        val level = onNodeWithContentDescription("Уровень рассуждения, High")
        model.assertIsDisplayed()
        level.assertIsDisplayed()

        runOnIdle {
            settings.value = AgentSettings(
                AgentSettings.Target("chat", "agent-session", draft = false), "codex",
                settings = listOf(
                    AgentSettings.Setting(
                        AcpSettingKey.ConfigOption("model"), "Model", null, null,
                        SessionSettings.Value.ChoiceId("agent-default"), currentConfirmed = true,
                        choices = listOf(SessionSettings.Choice("agent-default", "Agent default")),
                        owner = AgentSettings.Owner.InChat, placement = AgentSettings.Placement.Model,
                    ),
                ),
                warnings = listOf(),
            )
        }

        model.assertIsDisplayed()
        level.assertIsDisplayed()
        onNodeWithContentDescription("Модель, Agent default").assertDoesNotExist()
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalTestApi::class)
class HostedBootstrapInputTest {
    @Test
    fun shiftEnterInsertsLineAndEnterSubmitsExactlyTheVisibleDraft() = runDesktopComposeUiTest(960, 680) {
        val engine = Screen.ChatEnginePickerState.Choice("fixture", "Fixture")
        val picker = Screen.ChatEnginePickerState(confirmed = Screen.ChatEnginePickerState.Selection(engine,
            null, null))
        val bootstrap = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped,
            id = "bootstrap", picker = picker)
        var state by mutableStateOf(Screen(loading = false, sessionBootstrap = bootstrap))
        val actions = mutableListOf<AiStudioAction.SubmitSessionBootstrap>()
        val draft = MutableStateFlow(Screen.Draft())
        val live = MutableStateFlow(Screen.LiveText())
        setContent {
            HbTheme {
                AuroraWorkspace(state, draft, live,
                    backdrop = null, touch = false, showNavigation = false, onAction = { action ->
                        when (action) {
                            is AiStudioAction.EditDraft -> state = state.copy(sessionBootstrap =
                                state.sessionBootstrap?.copy(text = action.text))
                            is AiStudioAction.SubmitSessionBootstrap -> {
                                actions += action
                                state = state.copy(sessionBootstrap = state.sessionBootstrap?.copy(
                                    operation = Screen.SessionBootstrapState.Operation.CreatingSession))
                            }
                            else -> Unit
                        }
                    })
            }
        }
        val input = onNodeWithTag("chat-input")
        input.performSemanticsAction(SemanticsActions.RequestFocus)
        input.performTextInput("First")
        input.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
        input.performTextInput("Second")
        runOnIdle { assertEquals("First\nSecond", state.sessionBootstrap?.text) }
        input.performKeyInput { pressKey(Key.Enter) }
        onNodeWithTag("chat-send").assertIsNotEnabled()
        runOnIdle {
            assertEquals(1, actions.size)
            assertEquals("First\nSecond", actions.single().prompt)
            assertEquals(Screen.SessionBootstrapState.Project.Ungrouped, actions.single().project)
        }
    }
    @Test
    fun attachmentControlStaysVisibleAndTheTextFieldDoesNotMoveDuringImport() = runDesktopComposeUiTest(960, 680) {
        val engine = Screen.ChatEnginePickerState.Choice("fixture", "Fixture")
        val picker = Screen.ChatEnginePickerState(confirmed = Screen.ChatEnginePickerState.Selection(engine,
            null, null))
        val bootstrap = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped,
            id = "bootstrap", picker = picker)
        var state by mutableStateOf(Screen(loading = false, sessionBootstrap = bootstrap, allowsFileImport = true))
        val draft = MutableStateFlow(Screen.Draft())
        val live = MutableStateFlow(Screen.LiveText())
        setContent {
            HbTheme {
                AuroraWorkspace(state, draft, live, backdrop = null, touch = false,
                    showNavigation = false, onAction = {})
            }
        }
        val attach = onNodeWithTag("chat-attach")
        val field = onNodeWithTag("chat-input")
        attach.assertIsDisplayed().assertIsEnabled()
        val before = field.fetchSemanticsNode().boundsInRoot
        runOnIdle { state = state.copy(importingAttachmentsFor = setOf("bootstrap")) }
        attach.assertIsDisplayed().assertIsNotEnabled()
        val after = field.fetchSemanticsNode().boundsInRoot
        assertEquals(before.left, after.left)
        assertEquals(before.right, after.right)
        runOnIdle { state = state.copy(importingAttachmentsFor = setOf()) }
        attach.assertIsDisplayed().assertIsEnabled()
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.DeleteSurroundingTextCommand
import androidx.compose.ui.text.input.FinishComposingTextCommand
import androidx.compose.ui.text.input.SetComposingTextCommand
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal class AuroraComposerKeyboardTest {

    @Test
    fun heldEnterSendsOnceAndShiftEnterReplacesTheSelectionWithALineBreak() = runDesktopComposeUiTest {
        val state = TextFieldState("first removed second", TextRange(5, 14))
        var sends = 0
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                AuroraMarkdownField(
                    state, { sends++ }, touch = false, canSend = true, maxTextHeight = 180.dp, focused = true,
                    referenceDraftId = chatId, referenceProjectId = null, references = null, onAction = {},
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        val root = assertNotNull(field.fetchSemanticsNode().root)
        runOnIdle { root.shiftEnter() }
        runOnIdle {
            assertEquals("first\nsecond", state.text.toString())
            assertEquals(TextRange(6), state.selection)
            assertEquals(0, sends)
        }
        runOnIdle {
            root.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown, isShiftPressed = true))
            root.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown, isShiftPressed = true))
            root.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
            root.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            assertEquals("first\n\n\nsecond", state.text.toString())
            assertEquals(0, sends)
        }
        field.performKeyInput { pressKey(Key.Enter, pressDurationMillis = 650) }
        runOnIdle { assertEquals(1, sends) }
        field.performKeyInput { pressKey(Key.NumPadEnter) }
        runOnIdle { assertEquals(2, sends) }
        field.assertIsFocused()
    }

    @Test
    fun heldEnterAcceptsMarkdownCompletionWithoutSending() = verifyHeldCompletion(useMarkdown = true)

    @Test
    fun heldEnterAcceptsReferenceEditorCompletionWithoutSending() = verifyHeldCompletion(useMarkdown = false)

    @Test
    fun escapeDismissesTheMenuWithoutDeletingTheQuery() = verifyHeldCompletion(useMarkdown = true, dismiss = true)

    @Test
    fun disabledSendStillAllowsEditing() = runDesktopComposeUiTest {
        val state = TextFieldState("До")
        var sends = 0
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, { sends++ }, touch = false, canSend = false, maxTextHeight = 180.dp, focused = true,
                    referenceDraftId = chatId, referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(400.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        field.performKeyInput { pressKey(Key.Enter) }
        assertEquals("До", state.text.toString())
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
        assertEquals("До\n", state.text.toString())
        assertEquals(0, sends)
    }

    private fun verifyHeldCompletion(useMarkdown: Boolean, dismiss: Boolean = false) = runDesktopComposeUiTest {
        val state = TextFieldState("@re", TextRange(3))
        val legacy = mutableStateOf(TextFieldValue("@re", TextRange(3)))
        var sends = 0
        val results = PromptReferences(chatId, null, "re", listOf(
            PromptReferences.Entry(PromptReferences.Category.SessionFile, "report.txt", "file:///report.txt", null),
        ))
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                Box(Modifier.fillMaxSize()) {
                    if (useMarkdown) {
                        AuroraMarkdownField(
                            state, { sends++ }, touch = false, canSend = true, maxTextHeight = 180.dp, focused = true,
                            referenceDraftId = chatId, referenceProjectId = null, references = results, onAction = {},
                            modifier = Modifier.width(400.dp),
                        )
                    } else {
                        AuroraComposerField(
                            legacy.value, { legacy.value = it }, { sends++ }, touch = false, canSend = true,
                            maxTextHeight = 180.dp, focused = true, referenceDraftId = chatId,
                            referenceProjectId = null,
                            references = results, onAction = {}, onLineBreak = {}, modifier = Modifier.width(400.dp),
                        )
                    }
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        onNodeWithText("report.txt").assertExists()
        if (dismiss) {
            field.performKeyInput { pressKey(Key.Escape) }
            onNodeWithText("report.txt").assertDoesNotExist()
            assertEquals("@re", state.text.toString())
            field.performTextInput("x")
            assertEquals("@rex", state.text.toString())
            assertEquals(0, sends)
            return@runDesktopComposeUiTest
        }
        field.performKeyInput { keyDown(Key.Enter) }
        runOnIdle {
            val text = if (useMarkdown) state.text.toString() else legacy.value.text
            assertEquals("[report.txt](<file:///report.txt>) ", text)
        }
        field.performKeyInput { advanceEventTime(650); keyUp(Key.Enter) }
        runOnIdle { assertEquals(0, sends) }
        field.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(1, sends) }
        field.assertIsFocused()
    }

    @Test
    fun nativeBackspaceClearsANewListItemBeforeFollowingText() = runDesktopComposeUiTest {
        val list = "1) один\n2) ава\n3) авававав\n   вваав"
        val state = TextFieldState("$list\nПривет", TextRange(list.length))
        var input: PlatformTextInputMethodRequest? = null
        setContent {
            HbTheme {
                InterceptPlatformTextInput(interceptor = { request, _ ->
                    input = request
                    awaitCancellation()
                }) {
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 180.dp, focused = true,
                        referenceDraftId = chatId, referenceProjectId = null, references = null, onAction = {},
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        waitUntil { input != null }
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
        runOnIdle {
            assertEquals("$list\n4) \nПривет", state.text.toString())
            assertNotNull(input).onEditCommand(listOf(DeleteSurroundingTextCommand(1, 0)))
            assertEquals("$list\n\nПривет", state.text.toString())
            assertEquals(TextRange(list.length + 1), state.selection)
        }
    }

    @Test
    fun activeImeUsesEnterToFinishCompositionBeforeItCanSend() = runDesktopComposeUiTest {
        val state = TextFieldState()
        var input: PlatformTextInputMethodRequest? = null
        var sends = 0
        setContent {
            HbTheme {
                InterceptPlatformTextInput(interceptor = { request, _ ->
                    input = request
                    awaitCancellation()
                }) {
                    AuroraMarkdownField(
                        state, { sends++ }, touch = false, canSend = true, maxTextHeight = 180.dp, focused = true,
                        referenceDraftId = chatId, referenceProjectId = null, references = null, onAction = {},
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        waitUntil { input != null }
        runOnIdle {
            assertNotNull(input).onEditCommand(listOf(SetComposingTextCommand("変換", 1)))
            assertNotNull(state.composition)
        }
        field.performKeyInput { keyDown(Key.Enter) }
        runOnIdle {
            assertEquals(0, sends)
            assertNotNull(input).onEditCommand(listOf(FinishComposingTextCommand()))
        }
        field.performKeyInput { advanceEventTime(650); keyUp(Key.Enter) }
        runOnIdle { assertEquals(0, sends) }
        field.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(1, sends) }
    }

    @Test
    fun delayedDraftEchoPreservesFollowingInputAndSendsItWithTheAttachment() = runDesktopComposeUiTest {
        val draft = MutableStateFlow(Draft(chatId))
        val attachment = File("note", "notes.txt", "text", "notes")
        val messages = mutableListOf<String>()
        val updates = mutableListOf<String>()
        val screen = AiStudioScreenState(
            chat = Chat(chatId, "Test chat", "Test project"), attachments = listOf(attachment),
        )
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                AuroraLowerControls(
                    screen, draft, rememberLazyListState(), showTail = false, touch = false,
                    onAction = { action ->
                        when (action) {
                            is AiStudioAction.EditDraft -> updates.add(action.text)
                            AiStudioAction.Send -> messages.add(updates.last())
                            else -> Unit
                        }
                    },
                    maxPanelHeight = 240.dp, maxReferenceHeight = 320.dp,
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        onNodeWithText(attachment.name).assertExists()
        onNodeWithContentDescription("Отправить сообщение").assertIsEnabled()
        field.performTextInput("QA ")
        runOnIdle { assertEquals("QA ", updates.last()) }
        field.performTextInput("micro-")
        field.performTextInput("first")
        runOnIdle { draft.value = Draft(chatId, "QA ", selectionStart = 3, selectionEnd = 3) }
        field.assertTextContains("QA micro-first")
        runOnIdle { draft.value = Draft(chatId, "QA micro-", selectionStart = 9, selectionEnd = 9) }
        field.assertTextContains("QA micro-first")
        runOnIdle { assertEquals(listOf("QA ", "QA micro-", "QA micro-first"), updates) }
        val root = assertNotNull(field.fetchSemanticsNode().root)
        runOnIdle { root.shiftEnter() }
        field.performTextInput("line two")
        field.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(listOf("QA micro-first\nline two"), messages) }
        field.assertIsFocused()

        runOnIdle { draft.value = Draft(chatId, "Restored draft", selectionStart = 14, selectionEnd = 14) }
        field.assertTextContains("Restored draft")
        field.performTextInput("!")
        runOnIdle { assertEquals("Restored draft!", updates.last()) }
    }

    @Test
    fun attachmentOnlyDraftSendsOnAFreshEnterAfterConfirmation() = runDesktopComposeUiTest {
        val draft = MutableStateFlow(Draft(chatId))
        val attachment = File("note", "notes.txt", "text", "notes")
        val screen = mutableStateOf(AiStudioScreenState(
            chat = Chat(chatId, "Test chat", "Test project"), pendingAttachments = mapOf(chatId to listOf(attachment)),
        ))
        var sends = 0
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                AuroraLowerControls(
                    screen.value, draft, rememberLazyListState(), showTail = false, touch = false,
                    onAction = { if (it == AiStudioAction.Send) sends++ },
                    maxPanelHeight = 240.dp, maxReferenceHeight = 320.dp,
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение").focusField()
        val send = onNodeWithContentDescription("Отправить сообщение")
        send.assertIsNotEnabled()
        field.performKeyInput { keyDown(Key.Enter) }
        runOnIdle {
            screen.value = screen.value.copy(attachments = listOf(attachment), pendingAttachments = emptyMap())
        }
        onNodeWithText(attachment.name).assertExists()
        send.assertIsEnabled()
        field.performKeyInput { advanceEventTime(650); keyUp(Key.Enter) }
        runOnIdle { assertEquals(0, sends) }
        field.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(1, sends) }
    }

    private fun SemanticsNodeInteraction.focusField(): SemanticsNodeInteraction =
        performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }.assertIsFocused()

    private fun RootForTest.shiftEnter() {
        sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown, isShiftPressed = true))
        sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp, isShiftPressed = true))
    }

    private val chatId = "composer-test-chat"
}

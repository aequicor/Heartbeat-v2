package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerUndoTest {

    @Test
    fun undoRestoresTheReversedSelectionAfterTypingAReplacementLetterByLetter() {
        val source = "До **слова** после"
        val start = source.indexOf("слова")
        val end = start + "слова".length
        withField(source, TextRange(end)) { field, state ->
            field.performKeyInput {
                keyDown(Key.ShiftLeft)
                repeat(end - start) { pressKey(Key.DirectionLeft) }
                keyUp(Key.ShiftLeft)
            }
            val original = TextRange(end, start)
            state.assertDraft(source, original)
            val replacement = "правки"
            for (letter in replacement) field.performTextInput(letter.toString())
            val edited = "До **правки** после"
            val caret = TextRange(start + replacement.length)
            state.assertDraft(edited, caret)
            field.shortcut(Key.Z)
            state.assertDraft(source, original)
            field.shortcut(Key.Z, shift = true)
            state.assertDraft(edited, caret)
        }
    }

    @Test
    fun pastedMarkdownRestoresTheInsertionPointAndBothLineBreaks() {
        val source = "**Текст**\n\nКонец"
        val start = source.indexOf('\n') + 1
        val pasted = "```kt\nval answer = 42\n```"
        withField(source, TextRange(start), pasted) { field, state ->
            // Paste through Compose. The desktop shortcut also probes the operating system clipboard.
            paste(field, state)
            val edited = source.replaceRange(start, start, pasted)
            val caret = TextRange(start + pasted.length)
            state.assertDraft(edited, caret)
            field.shortcut(Key.Z)
            state.assertDraft(source, TextRange(start))
            field.shortcut(Key.Z, shift = true)
            state.assertDraft(edited, caret)
        }
    }

    @Test
    fun undoRestoresTheDirectionOfTheSelectionReplacedByPaste() {
        val source = "До [сайта](https://example.org) после"
        val start = source.indexOf("сайта")
        val selected = TextRange(start + "сайта".length, start)
        withField(source, selected, "ссылки") { field, state ->
            state.assertDraft(source, selected)
            paste(field, state)
            val edited = "До [ссылки](https://example.org) после"
            val caret = TextRange(start + "ссылки".length)
            state.assertDraft(edited, caret)
            field.shortcut(Key.Z)
            state.assertDraft(source, selected)
            field.shortcut(Key.Z, shift = true)
            state.assertDraft(edited, caret)
        }
    }

    @Test
    fun forwardWordDeletionRestoresTheCaretAndTheSelectedRange() {
        val source = "раз два три"
        val start = source.indexOf("два")
        for (original in listOf(TextRange(start), TextRange(start + 3, start))) {
            withField(source, original) { field, state ->
                field.shortcut(Key.Delete)
                state.assertDraft("раз  три", TextRange(start))
                field.shortcut(Key.Z)
                state.assertDraft(source, original)
                field.shortcut(Key.Z, shift = true)
                state.assertDraft("раз  три", TextRange(start))
            }
        }
    }

    @Test
    fun controlBackspaceDeletesAndRestoresOneWord() = verifyWordDeletion(Key.CtrlLeft)

    @Test
    fun commandBackspaceDeletesAndRestoresOneWord() = verifyWordDeletion(Key.MetaLeft)

    @Test
    fun leavingAndReturningToTheCaretEndsTheReplacement() {
        val source = "До **слова** после"
        val start = source.indexOf("слова")
        val selection = TextRange(start + "слова".length, start)
        withField(source, selection) { field, state ->
            field.performTextInput("а")
            field.performKeyInput {
                pressKey(Key.DirectionLeft)
                pressKey(Key.DirectionRight)
            }
            field.performTextInput("б")
            state.assertDraft("До **аб** после", TextRange(start + 2))
            field.shortcut(Key.Z)
            state.assertDraft("До **а** после", TextRange(start + 1))
            field.shortcut(Key.Z)
            state.assertDraft(source, selection)
        }
    }

    @Test
    fun aSinglePastedLetterDoesNotJoinThePrecedingReplacement() {
        val source = "До **слова** после"
        val start = source.indexOf("слова")
        val selection = TextRange(start + "слова".length, start)
        withField(source, selection, "в") { field, state ->
            field.performTextInput("а")
            field.performTextInput("б")
            paste(field, state)
            state.assertDraft("До **абв** после", TextRange(start + 3))
            field.shortcut(Key.Z)
            state.assertDraft("До **аб** после", TextRange(start + 2))
            field.shortcut(Key.Z)
            state.assertDraft(source, selection)
            field.shortcut(Key.Z, shift = true)
            state.assertDraft("До **аб** после", TextRange(start + 2))
            field.shortcut(Key.Z, shift = true)
            state.assertDraft("До **абв** после", TextRange(start + 3))
        }
    }

    @Test
    fun repeatingTheSameTextAfterUndoRespectsTheNewPasteBoundary() {
        val source = "До **слова** после"
        val start = source.indexOf("слова")
        val selection = TextRange(start + "слова".length, start)
        withField(source, selection, "б") { field, state ->
            field.performTextInput("а")
            field.performTextInput("б")
            field.shortcut(Key.Z)
            state.assertDraft(source, selection)

            field.performTextInput("а")
            paste(field, state)
            state.assertDraft("До **аб** после", TextRange(start + 2))
            field.shortcut(Key.Z)
            state.assertDraft("До **а** после", TextRange(start + 1))
            field.shortcut(Key.Z)
            state.assertDraft(source, selection)
            field.shortcut(Key.Z, shift = true)
            state.assertDraft("До **а** после", TextRange(start + 1))
        }
    }

    @Test
    fun retypingTheSameLastCharacterDoesNotUndoThePreviousDeletion() {
        val source = "До **слова** после"
        val start = source.indexOf("слова")
        val original = TextRange(start + "слова".length, start)
        withField(source, original, "б") { field, state ->
            field.performTextInput("а")
            field.performTextInput("б")
            field.performKeyInput { pressKey(Key.Backspace) }
            paste(field, state)
            state.assertDraft("До **аб** после", TextRange(start + 2))
            field.shortcut(Key.Z)
            state.assertDraft("До **а** после", TextRange(start + 1))
            field.shortcut(Key.Z)
            state.assertDraft("До **аб** после", TextRange(start + 2))
            field.shortcut(Key.Z)
            state.assertDraft(source, original)
            field.shortcut(Key.Z, shift = true)
            state.assertDraft("До **аб** после", TextRange(start + 2))
        }
    }

    @Test
    fun aProgrammaticInsertionHasItsOwnUndoStep() {
        val source = "До **слова** после"
        val start = source.indexOf("слова")
        val selection = TextRange(start + "слова".length, start)
        withField(source, selection) { field, state ->
            field.performTextInput("а")
            runOnIdle {
                state.edit {
                    replace(start + 1, start + 1, "б")
                    this.selection = TextRange(start + 2)
                }
            }
            field.shortcut(Key.Z)
            state.assertDraft("До **а** после", TextRange(start + 1))
            field.shortcut(Key.Z)
            state.assertDraft(source, selection)
        }
    }

    private fun verifyWordDeletion(modifier: Key) {
        val source = "три слова тут"
        withField(source) { field, state ->
            val result = "три слова "
            field.shortcut(Key.Backspace, modifier)
            state.assertDraft(result, TextRange(result.length))
            field.shortcut(Key.Z, modifier)
            state.assertDraft(source, TextRange(source.length))
            field.shortcut(Key.Z, modifier, shift = true)
            state.assertDraft(result, TextRange(result.length))
        }
    }

    @Test
    fun revealingAndHidingSyntaxDoesNotConsumeUndoOrClearRedo() {
        val source = "До **слова** тест"
        val edited = "До **слова** тесты"
        withField(source) { field, state ->
            fun traverse(text: String) {
                val edge = text.lastIndexOf(' ')
                field.performKeyInput { repeat(text.length - edge) { pressKey(Key.DirectionLeft) } }
                assertEquals(TextRange(edge), state.selection)
                assertEquals(text, field.displayText())
                field.performKeyInput { pressKey(Key.DirectionRight) }
                assertEquals(TextRange(edge + 1), state.selection)
                assertEquals(text.replace("**", ""), field.displayText())
            }

            field.performTextInput("ы")
            traverse(edited)
            field.shortcut(Key.Z)
            state.assertDraft(source, TextRange(source.length))
            traverse(source)
            field.shortcut(Key.Z, shift = true)
            state.assertDraft(edited, TextRange(edited.length))
        }
    }

    private fun ComposeUiTest.paste(field: SemanticsNodeInteraction, state: TextFieldState) {
        // Paste reads the clipboard asynchronously, even with an in-memory clipboard.
        val before = state.text.toString()
        field.performSemanticsAction(SemanticsActions.PasteText) { assertTrue(it()) }
        waitUntil(timeoutMillis = 5_000) { state.text.toString() != before }
        waitForIdle()
    }

    private fun TextFieldState.assertDraft(expected: String, range: TextRange) {
        assertEquals(expected, text.toString())
        assertEquals(range, selection)
    }

    private fun SemanticsNodeInteraction.displayText(): String {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single().layoutInput.text.text
    }

    private fun SemanticsNodeInteraction.shortcut(key: Key, modifier: Key = platformShortcut, shift: Boolean = false) {
        performKeyInput {
            keyDown(modifier)
            if (shift) keyDown(Key.ShiftLeft)
            pressKey(key)
            if (shift) keyUp(Key.ShiftLeft)
            keyUp(modifier)
        }
    }

    private fun withField(
        source: String,
        selection: TextRange = TextRange(source.length),
        pasted: String? = null,
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(800, 360) {
        val state = TextFieldState(source, selection)
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = pasted?.let(::draftClipEntry)

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                error("Unexpected clipboard write")
            }
        }
        setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                HbTheme {
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(620.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }

    private val platformShortcut = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
}

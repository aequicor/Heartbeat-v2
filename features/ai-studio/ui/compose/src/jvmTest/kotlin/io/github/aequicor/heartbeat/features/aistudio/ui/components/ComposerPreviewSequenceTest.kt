package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerPreviewSequenceTest {

    @Test
    fun continuingThenJoiningAnItemPreservesItsNeighbours() = withField { field, state ->
        val prefixes = listOf(
            "1) " to "   ", "- " to "  ", "- [x] " to "      ", "3. [ ] " to "       ",
            "> - " to ">   ", "- Родитель\n  - " to "    ", "- Родитель\n  1) " to "     ",
        )
        for ((prefix, indent) in prefixes) {
            for (tail in listOf("", "\nПосле", "\n\nПосле")) {
                val item = prefix + "тест"
                state.load("$item|$tail")
                field.key(Key.Enter, Key.AltLeft)
                state.expect("$item\n$indent|$tail")
                field.key(Key.DirectionLeft)
                state.expect("$item|\n$indent$tail")
                field.key(Key.DirectionRight)
                state.expect("$item\n$indent|$tail")
                field.performTextInput("Я")
                state.expect("$item\n${indent}Я|$tail")
                field.key(Key.DirectionLeft)
                field.key(Key.Backspace)
                state.expect("$item|Я$tail")
            }
        }
    }

    @Test
    fun forwardWordSelectionIncludesTheNextMarkerAndCompleteMarkdown() = withField { field, state ->
        val first = "1) тест"
        for (marker in listOf("2) ", "- ", "- [ ] ", "2. [x] ")) {
            for (word in listOf("слово", "**слово**", "[слово](https://example.org)", "user_id", "getUserName")) {
                val part = "\n$marker$word"
                state.load("$first|${part} дальше")
                field.key(Key.DirectionRight, Key.MetaLeft, Key.ShiftLeft)
                assertEquals(TextRange(first.length, first.length + part.length), state.selection, part)
            }
        }
    }

    @Test
    fun insertionAndBackspaceKeepTheOriginalGapAcrossNumberWidthChanges() = withField { field, state ->
        for (separator in listOf(")", ".")) {
            for (i in listOf(1, 8, 9, 99, 999)) {
                val head = "$i$separator Проект"
                val gap = "\n${i + 3}$separator Разрыв"
                val tail = "\n${i + 1}$separator Следующий$gap"
                state.load("$head|$tail")
                field.key(Key.Enter, Key.CtrlLeft)
                state.expect("$head\n${i + 1}$separator |\n${i + 2}$separator Следующий$gap")
                field.key(Key.Backspace)
                state.expect("$head\n|$tail")
            }
        }
    }

    @Test
    fun graphemeNavigationAndDeletionPreserveTheSurroundingWords() = withField { field, state ->
        for (unit in listOf("е\u0301", "👩🏽‍💻", "🇯🇵", "👨‍👩‍👧‍👧", "👍🏾", "а", "𝑥")) {
            val before = "до $unit| после"
            state.load(before)
            field.key(Key.DirectionLeft)
            state.expect("до |$unit после")
            field.key(Key.DirectionRight)
            state.expect(before)
            state.load(before)
            field.key(Key.Backspace)
            // Whether Backspace may remove an accent separately is an open product question.
            if (unit != "е\u0301") state.expect("до | после")
            field.key(Key.Z, Key.CtrlLeft)
            state.expect(before)
        }
    }

    private fun TextFieldState.load(marked: String) {
        edit {
            replace(0, length, marked.replace("|", ""))
            selection = TextRange(marked.indexOf('|'))
        }
    }

    private fun TextFieldState.expect(marked: String) {
        assertEquals(marked.replace("|", ""), text.toString(), marked)
        assertEquals(TextRange(marked.indexOf('|')), selection, marked)
    }

    private fun SemanticsNodeInteraction.key(key: Key, modifier: Key? = null, extra: Key? = null) {
        performKeyInput {
            if (modifier != null) keyDown(modifier)
            if (extra != null) keyDown(extra)
            pressKey(key)
            if (extra != null) keyUp(extra)
            if (modifier != null) keyUp(modifier)
        }
    }

    private fun withField(verify: (SemanticsNodeInteraction, TextFieldState) -> Unit) =
        runDesktopComposeUiTest(820, 580) {
            val state = TextFieldState()
            setContent {
                HbTheme {
                    AuroraMarkdownField(
                        state, { error("Unexpected send") }, touch = false, canSend = true,
                        maxTextHeight = 470.dp, focused = true, referenceDraftId = "audit",
                        referenceProjectId = null, references = null, onAction = {}, modifier = Modifier.width(520.dp),
                    )
                }
            }
            val field = onNodeWithContentDescription("Сообщение")
            field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
            verify(field, state)
        }
}

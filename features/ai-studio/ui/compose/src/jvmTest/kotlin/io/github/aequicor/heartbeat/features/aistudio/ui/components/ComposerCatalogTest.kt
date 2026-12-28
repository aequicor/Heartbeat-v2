package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerCatalogTest : ComposerListFixture() {
    private val modifiers = listOf(Key.CtrlLeft, Key.MetaLeft)

    @Test
    fun plainMovementAndLimits() {
        for ((source, first, second) in listOf(
            Triple("раз|два", Key.DirectionRight, Key.DirectionLeft),
            Triple("|начало", Key.DirectionLeft, Key.DirectionUp),
            Triple("конец|", Key.DirectionRight, Key.DirectionDown),
        )) {
            withList(source.replace("|", ""), source.indexOf('|')) { field, state ->
                field.key(first)
                val offset = if (source == "раз|два") 4 else source.indexOf('|')
                assertEquals(TextRange(offset), state.selection)
                field.key(second)
                state.expect(source)
                field.assertIsFocused()
            }
        }
    }

    @Test
    fun wordStopsAndIdentifiers() {
        for (modifier in modifiers) {
            withList("раз два три", 7) { field, state ->
                field.key(Key.DirectionLeft, modifier)
                state.expect("раз |два три")
                field.key(Key.DirectionLeft, modifier)
                state.expect("|раз два три")
                state.edit { selection = TextRange(4) }
                field.key(Key.DirectionRight, modifier)
                state.expect("раз два| три")
                field.key(Key.DirectionRight, modifier)
                state.expect("раз два три|")
            }
            withList("раз,  два", 6) { field, state ->
                field.key(Key.DirectionLeft, modifier)
                state.expect("|раз,  два")
            }
            withList("kotlin.math.PI", 0) { field, state ->
                for (stop in listOf(6, 11, 14)) {
                    field.key(Key.DirectionRight, modifier)
                    assertEquals(TextRange(stop), state.selection)
                }
            }
        }
    }

    @Test
    fun wordDeletionAndUndo() {
        val left = listOf(
            "раз два|три" to "раз |три", "раз два!  |" to "раз |",
            "А\n|Б" to "А|Б", "А\r\n|Б" to "А|Б", "kotlin.math.PI|" to "kotlin.math.|",
            "**слово|**" to "**|**", "До **слово**|" to "До |",
        )
        val right = listOf(
            "раз два|три" to "раз два|", "раз|,  два три" to "раз| три",
            "А|\nБ" to "А|Б", "А|\r\nБ" to "А|Б", "А|\n\nБ" to "А|\nБ",
            "kotlin.|math.PI" to "kotlin.|.PI", "**|слово**" to "**|**", "До |**слово**" to "До |",
        )
        for (modifier in modifiers) {
            for ((key, pairs) in listOf(Key.Backspace to left, Key.Delete to right)) {
                for ((before, after) in pairs) {
                    withList(before.replace("|", ""), before.indexOf('|')) { field, state ->
                        field.key(key, modifier)
                        state.expect(after)
                        field.key(Key.Z, modifier)
                        state.expect(before)
                    }
                }
            }
        }
    }

    @Test
    fun reverseWordSelectionDeletesOnlyTheSelectedRange() {
        for (key in listOf(Key.Backspace, Key.Delete)) {
            for (modifier in modifiers) {
                withList("До один два после") { field, state ->
                    state.edit { selection = TextRange(11, 3) }
                    field.key(key, modifier)
                    state.expect("До | после")
                    field.key(Key.Z, modifier)
                    assertEquals(TextRange(11, 3), state.selection)
                    assertEquals("До один два после", state.text.toString())
                }
            }
        }
    }

    @Test
    fun noHistoryStepAtTheEdgeAndNoStaleRedo() {
        for (modifier in modifiers) {
            for (key in listOf(Key.Backspace, Key.Delete)) {
                withList("") { field, state ->
                    field.performTextInput("текст")
                    if (key == Key.Backspace) state.edit { selection = TextRange.Zero }
                    val edge = state.selection
                    field.key(key, modifier)
                    assertEquals(edge, state.selection)
                    assertEquals("текст", state.text.toString())
                    field.key(Key.Z, modifier)
                    state.expect("|")
                    field.performTextInput("новое")
                    field.key(Key.Z, modifier, Key.ShiftLeft)
                    state.expect("новое|")
                }
            }
        }
    }

    @Test
    fun continuousListEditRestoresSelectionAndOriginalGaps() {
        val before = "1) А|\n2) Б\n3) В\n10) Г"
        val after = "1) А\n2) |\n3) Б\n4) В\n10) Г"
        for (modifier in modifiers) {
            withList(before.replace("|", ""), before.indexOf('|')) { field, state ->
                field.key(Key.Enter, Key.CtrlLeft)
                state.expect(after)
                field.key(Key.Z, modifier)
                state.expect(before)
                field.key(Key.Z, modifier, Key.ShiftLeft)
                state.expect(after)
            }
        }
    }

    @Test
    fun continuationPrefixAndCheckbox() {
        for (modifier in listOf(Key.CtrlLeft, Key.ShiftLeft)) {
            for ((source, after) in listOf(
                "2) два" to "3) ", "- А" to "- ", "+ А" to "+ ", "* А" to "* ", "- [x] готово" to "- [ ] ",
            )) {
                withList(source) { field, state ->
                    field.key(Key.Enter, modifier)
                    state.expect("$source\n$after|")
                    field.key(Key.Enter, modifier)
                    state.expect("$source\n|")
                }
            }
        }
    }

    @Test
    fun backspaceLeavesTextThenJoinsThePreviousItem() {
        withList("1) А\n2) текст", 8) { field, state ->
            field.key(Key.Backspace)
            state.expect("1) А\n|текст")
            field.key(Key.Backspace)
            state.expect("1) А|текст")
        }
        withList("1) А\n   - Б", 10) { field, state ->
            field.key(Key.Backspace)
            state.expect("1) А\n- |Б")
        }
    }

    @Test
    fun keepingShiftHeldAcrossEnterAndBackspaceExitsOnce() {
        val list = "3) А\n   Б"
        withList("$list\nПривет", list.length) { field, state ->
            field.performKeyInput {
                keyDown(Key.ShiftLeft)
                pressKey(Key.Enter)
                pressKey(Key.Backspace)
                keyUp(Key.ShiftLeft)
            }
            state.expect("$list\n|\nПривет")
            assertEquals(0f, field.layout().getLineLeft(3), 1f)
            field.key(Key.Backspace)
            state.expect("$list|\nПривет")
            assertEquals(0f, field.layout().getLineLeft(2), 1f)
        }
    }

    @Test
    fun editBoldAndStrikethroughInPlace() {
        withList("До **тет** после", 7) { field, state ->
            field.performTextInput("кс")
            state.expect("До **текс|т** после")
            state.edit { selection = TextRange(length) }
            assertEquals("До текст после", field.layout().layoutInput.text.text)
        }
        withList("До ~~было~~ после") { field, state ->
            val layout = field.layout()
            val point = layout.getBoundingBox(layout.layoutInput.text.text.indexOf("ыло")).center
            field.performMouseInput { click(point) }
            assertTrue("~~было~~" in field.layout().layoutInput.text.text)
            state.edit { selection = TextRange(5, 9) }
            field.performTextInput("стало")
            state.expect("До ~~стало|~~ после")
            state.edit { selection = TextRange(length) }
            assertEquals("До стало после", field.layout().layoutInput.text.text)
        }
    }

    @Test
    fun plainInputAndSequentialInlineReveals() {
        withList("") { field, state ->
            field.performTextInput("Привет")
            state.expect("Привет|")
            assertEquals("Привет", field.layout().layoutInput.text.text)
        }
        val link = "[три](https://example.org)"
        val source = "**один** *два* $link"
        withList(source) { field, state ->
            for ((word, expected) in listOf(
                "один" to "**один** два три", "два" to "один *два* три", "три" to "один два $link",
            )) {
                val layout = field.layout()
                val glyph = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(word) + 1)
                field.performMouseInput { advanceEventTime(700); click(glyph.center) }
                assertEquals(expected, field.layout().layoutInput.text.text)
                assertEquals(source, state.text.toString())
            }
        }
    }

    @Test
    fun clickingInnerThenOuterEmphasisKeepsAllLetters() {
        val source = "**первое *второе* третье** после"
        withList(source) { field, state ->
            for ((word, expected) in listOf(
                "второе" to "первое *второе* третье после",
                "третье" to "**первое второе третье** после",
            )) {
                val layout = field.layout()
                val point = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(word) + 2).center
                field.performMouseInput { advanceEventTime(700); click(point) }
                assertEquals(expected, field.layout().layoutInput.text.text)
                assertEquals(source, state.text.toString())
            }
        }
    }

    private fun TextFieldState.expect(marked: String) {
        assertEquals(marked.replace("|", ""), text.toString(), marked)
        assertEquals(TextRange(marked.indexOf('|')), selection, marked)
    }
}

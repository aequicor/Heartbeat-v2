package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
internal class ComposerCatalogCommandsTest : ComposerListFixture() {
    @Test
    fun directDeleteAndIndentationCommands() {
        for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            withList("```kt\n    }") { field, state ->
                field.key(Key.Backspace, modifier)
                assertEquals("```kt\n    ", state.text.toString())
                field.key(Key.Backspace, modifier)
                assertEquals("```kt\n", state.text.toString())
            }
            for ((offset, remainder) in listOf(0 to "kt", 3 to "```")) {
                withList("```kt\nx\n```", offset) { field, state ->
                    field.key(Key.Delete, modifier)
                    assertEquals("$remainder\nx\n```", state.text.toString())
                    assertEquals(TextRange(offset), state.selection)
                }
            }
        }
    }

    @Test
    fun splittingAtTheCaretCreatesOneItem() {
        for (modifier in listOf(Key.CtrlLeft, Key.ShiftLeft)) {
            withList("2) частьвторая", 8) { field, state ->
                field.key(Key.Enter, modifier)
                assertEquals("2) часть\n3) вторая", state.text.toString())
                assertEquals(TextRange(12), state.selection)
            }
        }
        withList("1) А  \nПосле", 4) { field, state ->
            field.key(Key.Enter, Key.CtrlLeft)
            field.key(Key.Backspace)
            assertEquals("1) А\n  \nПосле", state.text.toString())
            assertEquals(TextRange(5), state.selection)
        }
    }

    @Test
    fun tabAndShiftTabMoveDescendantsExactlyOnce() {
        val source = "- А\n- Б\n  - В\n- Г"
        withList(source, source.indexOf("Б") + 1) { field, state ->
            field.key(Key.Tab)
            assertEquals("- А\n  - Б\n    - В\n- Г", state.text.toString())
            field.key(Key.Tab, Key.ShiftLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(source.indexOf("Б") + 1), state.selection)
        }
    }

    @Test
    fun deletingCompleteRowsKeepsIntentionalNumbering() {
        val source = "1) А\n2) Б\n3) В\n4) Г\n8) Д"
        withList(source) { field, state ->
            state.edit { selection = TextRange(5, 14) }
            field.key(Key.Delete)
            assertEquals("1) А\n2) Г\n8) Д", state.text.toString())
            assertEquals(TextRange(5), state.selection)
        }
        withList("1) А\n2) Б\n3) В") { field, state ->
            state.edit { selection = TextRange(0, 4) }
            field.key(Key.Delete)
            assertEquals("1) Б\n2) В", state.text.toString())
            assertEquals(TextRange.Zero, state.selection)
        }
        val code = "```text\n1) А\n2) Б\n3) В\n```"
        withList(code) { field, state ->
            state.edit { selection = TextRange(code.indexOf("2)"), code.indexOf("3)")) }
            field.key(Key.Delete)
            assertEquals(code.replace("2) Б\n", ""), state.text.toString())
        }
    }

    @Test
    fun numberAndCheckboxHaveIndependentClickTargets() {
        val source = "12) [x] задача"
        withList(source) { field, state ->
            val layout = field.layout()
            val checkbox = layout.getBoundingBox(layout.layoutInput.text.text.indexOf('☑')).center
            field.performMouseInput { click(checkbox) }
            assertEquals("12) [ ] задача", state.text.toString())
            val digit = field.layout().getCursorRect(1).center
            field.performMouseInput { advanceEventTime(700); click(digit) }
            assertEquals(TextRange(1), state.selection)
            assertEquals("12) [ ] задача", state.text.toString())
        }
    }

    @Test
    fun movingThroughAnExistingMarkerDoesNotChangeSpacing() = withList("1)", 0) { field, state ->
        repeat(2) { field.key(Key.DirectionRight) }
        field.key(Key.DirectionLeft)
        assertEquals("1)", state.text.toString())
        assertEquals(TextRange(1), state.selection)
    }

    @Test
    fun deletingTheOnlyLetterRestoresTheHangingColumn() = withList("100. текст") { field, state ->
        val x = field.layout().getCursorRect(5).left
        field.key(Key.Enter, Key.AltLeft)
        val blank = field.layout()
        val at = blank.getCursorRect(blank.layoutInput.text.length)
        assertEquals(x, at.left, 1f)
        field.performTextInput("А")
        val typed = field.layout()
        assertEquals(at.height, typed.getCursorRect(typed.layoutInput.text.length).height, 1f)
        field.key(Key.Backspace)
        assertEquals("100. текст\n     ", state.text.toString())
        val restored = field.layout()
        assertEquals(x, restored.getCursorRect(restored.layoutInput.text.length).left, 1f)
    }

    @Test
    fun blankLineAndManualNumbersSurviveReturningToTheItem() {
        val source = "1. А\n1. Б\n4. В\n\nПосле"
        withList(source) { field, state ->
            for (word in listOf("Б", "В", "После", "В")) {
                state.edit { selection = TextRange(source.indexOf(word)) }
                val layout = field.layout()
                assertEquals(5, layout.lineCount)
                assertEquals(0f, layout.getLineLeft(4), 1f)
                assertEquals(source, state.text.toString())
            }
        }
    }

    @Test
    fun aTenthLineOnlyWidensItsOwnGutter() {
        val source = "```kt\n" + "first\n".repeat(9) + "```\nсередина\n```kt\nsecond\n```\nПосле"
        withList(source, 0) { field, state ->
            fun x(word: String): Float {
                val layout = field.layout()
                return layout.getCursorRect(layout.layoutInput.text.text.indexOf(word)).left
            }
            val first = x("first")
            val second = x("second")
            val middle = x("середина")
            state.edit { selection = TextRange(source.indexOf("first")) }
            field.performTextInput("zero\n")
            kotlin.test.assertTrue(x("first") > first)
            assertEquals(second, x("second"))
            assertEquals(middle, x("середина"))
        }
    }
}

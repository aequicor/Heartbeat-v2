package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
internal class ComposerMultilevelTest : ComposerListFixture() {
    @Test
    fun autoRowsRestartForEachParent() {
        val source = "1. А\n2. Б\n3. В\n4. Г\n5. Д\n6. "
        withList(source) { field, state ->
            val reverse = TextRange(source.indexOf("4."), source.indexOf("2."))
            state.edit { selection = reverse }
            field.key(Key.Tab)
            val moved = "1. А\n   а) Б\n   б) В\n2. Г\n3. Д\n4. "
            assertEquals(moved, state.text.toString())
            assertEquals(TextRange(moved.indexOf("2."), source.indexOf("2.")), state.selection)
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
            assertEquals(reverse, state.selection)
            field.key(Key.Z, Key.MetaLeft, Key.ShiftLeft)
            assertEquals(moved, state.text.toString())
            state.edit { selection = TextRange(length) }
            field.key(Key.Tab)
            assertEquals(moved.dropLast(3) + "   а) ", state.text.toString())
            assertEquals(TextRange(state.text.length), state.selection)
        }
    }

    @Test
    fun continueStylesAndDisambiguateNeighbours() {
        for ((source, next) in listOf(
            "9) текст" to "10)", "007. А" to "008.", "a) план" to "b)", "A. План" to "B.",
            "а) план" to "б)", "б) тест" to "в)", "iii. три" to "iv.", "ix. девять" to "x.",
            "IX) девять" to "X)", "h. А\ni. Б" to "j.", "H) А\nI) Б" to "J)",
            "i. А\nii. Б" to "iii.", "1. А\n   1.1. Б" to "   1.2.",
        )) {
            withList(source) { field, state ->
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("$source\n$next ", state.text.toString())
                field.performTextInput("тест")
                assertEquals("$source\n$next тест", state.text.toString())
            }
        }
    }

    @Test
    fun typedPathsDoNotBreakVersionsAndInitialsStayLiteral() {
        for (text in listOf("А. Пушкин", "г. Москва", "см. рис. IV", "https://a.b", "Версия 1.5.2")) {
            withList(text) { field, state ->
                assertEquals(text, field.layout().layoutInput.text.text)
                assertEquals(null, ComposerListDocument(state.text.toString()).at(0))
            }
        }
        withList("1. А\n   ") { field, state ->
            for (char in "1.2. Б") field.performTextInput(char.toString())
            assertEquals("1. А\n   1.2. Б", state.text.toString())
            field.key(Key.Enter, Key.CtrlLeft)
            assertEquals("1. А\n   1.2. Б\n   1.3. ", state.text.toString())
        }
    }

    @Test
    fun continuationUsesTheSelectedAlphabetAfterWidthOrCaseChanges() {
        for (modifier in listOf(Key.ShiftLeft, Key.CtrlLeft)) {
            for ((previous, next) in listOf("IX)" to "X)", "б)" to "в)", "A." to "B.", "xiv." to "xv.")) {
                withList("$previous текст") { field, state ->
                    field.key(Key.Enter, modifier)
                    assertEquals("$previous текст\n$next ", state.text.toString())
                }
            }
        }
    }

    @Test
    fun undoingAFreshRomanMarkerDoesNotMoveTheParagraph() {
        val source = "ii. тест\nПосле"
        withList(source, source.indexOf('\n')) { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("ii. тест\niii. \nПосле", state.text.toString())
            field.key(Key.Backspace)
            assertEquals("ii. тест\n\nПосле", state.text.toString())
        }
    }

    @Test
    fun thirdLevelContinuesInRomanAndCheckedTasksKeepTheirFlags() {
        withList("1. А\n   а) Б\n   б) В") { field, state ->
            field.key(Key.Tab)
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("1. А\n   а) Б\n      i. В\n      ii. ", state.text.toString())
        }
        withList("- [x] А") { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            field.key(Key.Tab)
            assertEquals("- [x] А\n  - [ ] ", state.text.toString())
        }
    }

    @Test
    fun existingHandWrittenNumbersRemainUnchangedWhenReopened() {
        val source = "1. А\n   2. Б\n   3. В\n4. Г"
        repeat(2) {
            withList(source) { field, state ->
                for (offset in source.indices) {
                    state.edit { selection = TextRange(offset) }
                    assertEquals(source, field.layout().renderedLines())
                }
                assertEquals(source, state.text.toString())
            }
        }
    }
}

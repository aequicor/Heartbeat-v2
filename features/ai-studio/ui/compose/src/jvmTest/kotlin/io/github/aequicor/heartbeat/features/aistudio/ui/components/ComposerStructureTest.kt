package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerStructureTest : ComposerListFixture() {
    @Test
    fun anIndentedRootExitsButAnActualChildMovesUpOneLevel() {
        for (key in listOf(Key.Enter, Key.Backspace)) {
            val modifier = if (key == Key.Enter) Key.ShiftLeft else null
            for ((before, after) in listOf(
                " - " to "",
                " 1. " to "",
                " - А\n - " to " - А\n",
                "- А\n  - Б\n  - " to "- А\n  - Б\n- ",
                "1) А\n   - " to "1) А\n- ",
            )) {
                withList(before) { field, state ->
                    field.key(key, modifier)
                    assertEquals(after, state.text.toString(), before)
                    assertEquals(TextRange(after.length), state.selection)
                    field.key(Key.Z, Key.CtrlLeft)
                    assertEquals(before, state.text.toString())
                    field.key(Key.Z, Key.CtrlLeft, Key.ShiftLeft)
                    assertEquals(after, state.text.toString())
                }
            }
        }
    }

    @Test
    fun promotionOnlyShiftsTheContinuousParentSuffixAndItsChildren() {
        val prefix = "1. a\n\n   1. b\n\n"
        val before = prefix + "   2. "
        val after = prefix + "2. "
        for ((tail, expected) in listOf(
            "2. d\n3. e\n8. f" to "3. d\n4. e\n8. f",
            "4. d" to "4. d",
            "2) d" to "2) d",
            "2. d\n   1. child\n3. e" to "3. d\n   1. child\n4. e",
        )) {
            val original = "$before\n\n$tail"
            withList(original, before.length) { field, state ->
                field.key(Key.Enter, Key.CtrlLeft)
                assertEquals("$after\n\n$expected", state.text.toString())
                assertEquals(TextRange(after.length), state.selection)
                field.key(Key.Z, Key.MetaLeft)
                assertEquals(original, state.text.toString())
                assertEquals(TextRange(before.length), state.selection)
                field.key(Key.Z, Key.MetaLeft, Key.ShiftLeft)
                assertEquals("$after\n\n$expected", state.text.toString())
                assertEquals(TextRange(after.length), state.selection)
            }
        }
    }

    @Test
    fun openingCodeDoesNotContinueTheSurroundingList() {
        for (prefix in listOf("- ", "> - ", "1) ")) {
            for (marker in listOf("```kt", "~~~foo", "```mermaid")) {
                for (modifier in listOf(Key.CtrlLeft, Key.ShiftLeft)) {
                    val source = prefix + marker
                    withList(source) { field, state ->
                        field.key(Key.Enter, modifier)
                        assertEquals("$source\n", state.text.toString())
                        assertEquals(TextRange(source.length + 1), state.selection)
                        field.performTextInput("x")
                        assertEquals("$source\nx", state.text.toString())
                        field.assertIsFocused()
                    }
                }
            }
        }
    }

    @Test
    fun deletingAWholeItemKeepsAnIndependentBlankLine() {
        val source = "1) А\n2) Б\n\nПосле"
        withList(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("2)"), source.indexOf("\n\n")) }
            field.key(Key.Delete)
            assertEquals("1) А\n\nПосле", state.text.toString())
            assertEquals(TextRange(5), state.selection)
        }
    }

    @Test
    fun aWrappedItemUsesVisualRowsWithoutInsertingMarkers() {
        val source = "1) " + "слово ".repeat(60)
        withList(source, 6) { field, state ->
            val layout = field.layout()
            assertTrue(layout.lineCount > 2)
            field.key(Key.DirectionDown)
            assertEquals(1, layout.getLineForOffset(state.selection.end))
            assertEquals(source, state.text.toString())
        }
    }
}

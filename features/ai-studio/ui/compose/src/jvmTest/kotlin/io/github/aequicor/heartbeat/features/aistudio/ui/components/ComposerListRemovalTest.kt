package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
internal class ComposerListRemovalTest : ComposerListFixture() {

    @Test
    fun deletingSelectedItemsRenumbersTheRunAndUndoesAsOneEdit() {
        val source = "1) А\n2) Б\n   - внутри\n3) В\n4) Г\n8) Д"
        val start = source.indexOf("2)")
        val end = source.indexOf("4)")
        for (key in listOf(Key.Backspace, Key.Delete)) {
            for (modifier in listOf(null, Key.MetaLeft)) {
                withList(source) { field, state ->
                    state.edit { selection = TextRange(end, start) }
                    field.key(key, modifier)
                    assertEquals("1) А\n2) Г\n8) Д", state.text.toString())
                    assertEquals(TextRange(start), state.selection)
                    field.key(Key.Z, Key.MetaLeft)
                    assertEquals(source, state.text.toString())
                    assertEquals(TextRange(end, start), state.selection)
                }
            }
        }
    }

    @Test
    fun deletingOneLineClosesTheGapAndAdjustsFollowingChildren() {
        val source = "8. А\n9. Б\n10. В\n    - ребёнок\n11. Г\n12) Д"
        withList(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("9."), source.indexOf("Б") + 1) }
            field.key(Key.Delete)
            assertEquals("8. А\n9. В\n   - ребёнок\n10. Г\n12) Д", state.text.toString())
        }
    }

    @Test
    fun paragraphAfterListHasTheSameCompactGapAsBeforeIt() {
        val source = "До\n1) один\n2) два\nПосле"
        withList(source) { field, _ ->
            val layout = field.layout()
            assertEquals(28f, layout.getLineTop(1) - layout.getLineTop(0), 1f)
            assertEquals(26f, layout.getLineTop(3) - layout.getLineTop(2), 1f)
        }
        withList(source.replace("\nПосле", "\n\nПосле")) { field, _ ->
            assertEquals(5, field.layout().lineCount)
        }
    }

    @Test
    fun removingANestedItemLeavesParentNumbersAlone() {
        val source = "1) А\n   1. Б\n   2. В\n   3. Г\n2) Д"
        withList(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("   2."), source.indexOf("   3.")) }
            field.key(Key.Backspace)
            assertEquals("1) А\n   1. Б\n   2. Г\n2) Д", state.text.toString())
        }
    }

    @Test
    fun deletingListLookingTextInCodeDoesNotRenumber() {
        val source = "```text\n1) А\n2) Б\n3) В\n```"
        withList(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("2)"), source.indexOf("3)")) }
            field.key(Key.Backspace)
            assertEquals(source.replace("2) Б\n", ""), state.text.toString())
        }
    }

    @Test
    fun closingANumberedMarkerInsertsASpaceAndStartsAList() {
        for (prefix in listOf("", "Выводы:\n", "1) один\n")) {
            withList(prefix) { field, state ->
                field.performTextInput("1")
                field.performTextInput(")")
                assertEquals("${prefix}1) ", state.text.toString())
                assertEquals(TextRange(prefix.length + 3), state.selection)
                field.performTextInput("пункт")
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("${prefix}1) пункт\n2) ", state.text.toString())
            }
        }
    }

    @Test
    fun ordinaryClosingParenthesesDoNotStartLists() {
        for (prefix in listOf("вызов(1", "```kt\n1", "    1", "пример 1")) {
            withList(prefix) { field, state ->
                field.performTextInput(")")
                assertEquals("$prefix)", state.text.toString())
            }
        }
    }

    @Test
    fun completeRowsWithoutTheirSeparatorsLeaveNoEmptyItem() {
        for (separator in listOf("\n", "\r\n")) {
            val rows = listOf("1) один", "2) два", "3) три", "4) четыре")
            val source = rows.joinToString(separator)
            for (indices in listOf(0..0, 1..1, 1..2, 3..3)) {
                val start = source.indexOf(rows[indices.first])
                val end = source.indexOf(rows[indices.last]) + rows[indices.last].length
                withList(source) { field, state ->
                    state.edit { selection = TextRange(end, start) }
                    field.key(Key.Backspace)
                    val expected = rows.filterIndexed { i, _ -> i !in indices }
                        .mapIndexed { i, row -> "${i + 1}) ${row.substringAfter(") ")}" }
                    assertEquals(expected.joinToString(separator), state.text.toString())
                    field.key(Key.Z, Key.MetaLeft)
                    assertEquals(source, state.text.toString())
                    assertEquals(TextRange(end, start), state.selection)
                }
            }
        }
    }

    @Test
    fun movingAcrossAClosingMarkerDoesNotEditTheSource() = withList("1)", 0) { field, state ->
        repeat(2) { field.key(Key.DirectionRight) }
        assertEquals("1)", state.text.toString())
    }

    @Test
    fun deletingABulletClosesOnlyItsOwnRow() {
        val source = "- первый\n- второй\n- третий"
        withList(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("- второй"), source.lastIndexOf('\n')) }
            field.key(Key.Delete)
            assertEquals("- первый\n- третий", state.text.toString())
            state.edit { selection = TextRange(2, "- первый".length) }
            field.key(Key.Delete)
            assertEquals("- \n- третий", state.text.toString())
        }
    }
}

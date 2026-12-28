package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
internal class ComposerExtendedRowsTest : ComposerListFixture() {
    @Test
    fun movingSelectedParentsKeepsBothCheckboxesAndBackwardSelection() {
        val source = "1. А\n2. Б\n   - [x] да\n3. В\n   - [ ] нет\n4. Г"
        val target = "1. А\n   а) Б\n      - [x] да\n   б) В\n      - [ ] нет\n2. Г"
        fun backwards(text: String) = TextRange(text.indexOf('В') + 1, text.indexOf('Б'))
        withList(source) { field, state ->
            state.edit { selection = backwards(source) }
            field.key(Key.Tab)
            assertEquals(target, state.text.toString())
            assertEquals(backwards(target), state.selection)
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(source, state.text.toString())
            assertEquals(backwards(source), state.selection)
            field.key(Key.Z, Key.CtrlLeft, Key.ShiftLeft)
            assertEquals(target, state.text.toString())
            assertEquals(backwards(target), state.selection)
        }
    }

    @Test
    fun allMarkerFamiliesStayLiteralInFencedCode() {
        for (marker in listOf("1.", "a)", "A.", "а)", "i.", "IV.", "1.2.", "-", "- [x]")) {
            val line = "```text\n$marker пример"
            val source = "$line\n```"
            withList(source, line.length) { field, state ->
                val editing = ComposerListEditing(state)
                assertNull(editing.formatAt(source.indexOf(marker, 8)))
                assertEquals(source, field.layout().renderedLines())
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("$line\n\n```", state.text.toString())
                field.key(Key.Backspace)
                assertEquals(source, state.text.toString())
                field.key(Key.Backspace)
                assertEquals(line.dropLast(1) + "\n```", state.text.toString())
                assertEquals(TextRange(line.length - 1), state.selection)
            }
        }
    }

    @Test
    fun typedInitialsRemainLiteralDuringPauses() {
        for (phrase in listOf("А. Пушкин", "г. Москва", "см. рис. IV", "[г. Москва](https://example.org)")) {
            withList("") { field, state ->
                for (letter in phrase) {
                    field.performTextInput(letter.toString())
                    field.performKeyInput { advanceEventTime(800) }
                    assertEquals(0f, field.layout().getLineLeft(0), 1f, state.text.toString())
                }
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("$phrase\n", state.text.toString())
            }
        }
    }
}

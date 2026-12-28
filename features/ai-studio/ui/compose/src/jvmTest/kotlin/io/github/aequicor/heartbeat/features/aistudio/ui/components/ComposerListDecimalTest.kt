package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
internal class ComposerListDecimalTest : ComposerListFixture() {
    @Test
    fun aDotCompletesTheNumberWithOneSpace() {
        for (manual in listOf(true, false)) {
            withList("1") { field, state ->
                field.performTextInput(".")
                assertEquals("1. ", state.text.toString())
                if (manual) field.performTextInput(" ")
                assertEquals(TextRange(3), state.selection)
                field.performTextInput("пункт")
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("1. пункт\n2. ", state.text.toString())
            }
        }
    }

    @Test
    fun aDigitImmediatelyAfterADotMakesAPlainDecimal() {
        for (number in listOf("1.5", "12.34", "0.01", "1.5.2")) {
            withList("") { field, state ->
                for (char in number) field.performTextInput(char.toString())
                assertEquals(number, state.text.toString())
                assertEquals(TextRange(number.length), state.selection)
                assertEquals(0f, field.layout().getLineLeft(0), 1f)
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("$number\n", state.text.toString())
            }
        }
    }

    @Test
    fun anExplicitSpaceOrParenthesisLetsTheItemStartWithADigit() {
        for (separator in listOf(".", ")")) {
            withList("1") { field, state ->
                field.performTextInput(separator)
                if (separator == ".") field.performTextInput(" ")
                field.performTextInput("5")
                field.performTextInput(" минут")
                assertEquals("1$separator 5 минут", state.text.toString())
            }
        }
    }

    @Test
    fun aDotInCodeOrProseDoesNotInsertASpace() {
        for (prefix in listOf("```kt\n1", "Версия 1", "    1")) {
            withList(prefix) { field, state ->
                field.performTextInput(".")
                assertEquals("$prefix.", state.text.toString())
            }
        }
    }

    @Test
    fun decimalNeverMovesTheFirstDigitDuringTyping() {
        for (prefix in listOf("", "Абзац\n")) {
            withList(prefix) { field, _ ->
                field.performTextInput("1")
                val initial = field.layout().getCursorRect(prefix.length)
                for (char in ".5") {
                    field.performTextInput(char.toString())
                    val layout = field.layout()
                    assertEquals(initial, layout.getCursorRect(prefix.length), "after $prefix$char")
                    val end = layout.layoutInput.text.length
                    if (char == '.') {
                        assertEquals(layout.getCursorRect(prefix.length + 2).left, layout.getCursorRect(end).left, 1f)
                    }
                }
            }
        }
    }

    @Test
    fun aSpaceOrTextConfirmsTheListIndent() {
        for (confirmation in listOf(" ", "пункт")) {
            withList("1") { field, _ ->
                field.performTextInput(".")
                assertEquals(0f, field.layout().getLineLeft(0), 1f)
                field.performTextInput(confirmation)
                assertEquals(16f, field.layout().getLineLeft(0), 1f)
            }
        }
    }
}

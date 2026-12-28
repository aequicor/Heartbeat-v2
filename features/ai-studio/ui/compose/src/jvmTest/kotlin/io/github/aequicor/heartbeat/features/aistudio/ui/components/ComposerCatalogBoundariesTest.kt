package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerCatalogBoundariesTest : ComposerListFixture() {
    private val modifiers = listOf(Key.CtrlLeft, Key.MetaLeft)

    @Test
    fun identifierSelectionPreservesDirection() {
        val source = "```kt\nuser_id getUserName\n```"
        for (modifier in modifiers) {
            val start = source.indexOf("user_id")
            withList(source, start + 7) { field, state ->
                field.key(Key.DirectionLeft, modifier)
                assertEquals(TextRange(start), state.selection)
                field.key(Key.DirectionRight, modifier, Key.ShiftLeft)
                assertEquals(TextRange(start, start + 7), state.selection)
                val end = source.indexOf("\n```")
                state.edit { selection = TextRange(end) }
                field.key(Key.DirectionLeft, modifier, Key.ShiftLeft)
                assertEquals(TextRange(end, source.indexOf("getUserName")), state.selection)
            }
        }
    }

    @Test
    fun fenceAndLanguageAreSeparateDirectedSteps() {
        val source = "До\n```kotlin\nx\n```"
        val start = source.indexOf('`')
        val language = source.indexOf("kotlin")
        val end = language + "kotlin".length
        for (modifier in modifiers) {
            withList(source, language) { field, state ->
                field.key(Key.DirectionLeft, modifier, Key.ShiftLeft)
                assertEquals(TextRange(language, start), state.selection)
                state.edit { selection = TextRange(end) }
                field.key(Key.DirectionLeft, modifier, Key.ShiftLeft)
                assertEquals(TextRange(end, language), state.selection)
                field.key(Key.DirectionLeft, modifier, Key.ShiftLeft)
                assertEquals(TextRange(end, start), state.selection)
                state.edit { selection = TextRange(end) }
                field.key(Key.Backspace, modifier)
                assertEquals("До\n```\nx\n```", state.text.toString())
                field.key(Key.Backspace, modifier)
                assertEquals("До\n\nx\n```", state.text.toString())
            }
        }
    }

    @Test
    fun individualFenceStopsAndBothDeletionDirections() {
        val source = "До\n```kt\nx\n```\nПосле"
        val start = source.indexOf('`')
        withList(source, start + 3) { field, state ->
            for (i in 2 downTo 0) {
                field.key(Key.DirectionLeft)
                assertEquals(TextRange(start + i), state.selection)
            }
            for (i in 1..3) {
                field.key(Key.DirectionRight)
                assertEquals(TextRange(start + i), state.selection)
            }
        }
        for (modifier in modifiers) {
            withList(source) { field, state ->
                for (lineBreak in source.indices.filter { source[it] == '\n' }) {
                    state.edit { selection = TextRange(lineBreak) }
                    field.key(Key.Delete, modifier)
                    assertEquals(source, state.text.toString())
                    state.edit { selection = TextRange(lineBreak + 1) }
                    field.key(Key.Backspace, modifier)
                    assertEquals(source, state.text.toString())
                }
            }
        }
    }

    @Test
    fun continuationJoinIsOneReversibleStep() {
        for ((key, separator) in listOf(Key.Backspace to "\n", Key.Delete to "\r\n")) {
            val source = "1) А${separator}   Б"
            val caret = if (key == Key.Delete) 4 else source.indexOf('Б')
            withList(source, caret) { field, state ->
                field.key(key)
                assertEquals("1) АБ", state.text.toString())
                assertEquals(TextRange(4), state.selection)
                field.key(Key.Z, Key.CtrlLeft)
                assertEquals(source, state.text.toString())
                assertEquals(TextRange(caret), state.selection)
            }
        }
    }

    @Test
    fun rowRemovalRespectsTheUserSelectionAndCrlf() {
        val source = "1) А\n2) Б\n3) В"
        val start = source.indexOf("2)")
        val end = source.indexOf("Б") + 1
        for (modifier in modifiers) {
            withList(source) { field, state ->
                state.edit { selection = TextRange(end, start) }
                field.key(Key.Delete, modifier)
                assertEquals("1) А\n2) В", state.text.toString())
                assertEquals(TextRange(start), state.selection)
                field.key(Key.Z, modifier)
                assertEquals(TextRange(end, start), state.selection)
                state.edit { selection = TextRange(end - 1, end) }
                field.key(Key.Backspace)
                assertEquals("1) А\n2) \n3) В", state.text.toString())
            }
        }
        val windows = source.replace("\n", "\r\n")
        withList(windows) { field, state ->
            state.edit { selection = TextRange(windows.indexOf("2)"), windows.indexOf("3)")) }
            field.key(Key.Delete)
            assertEquals("1) А\r\n2) В", state.text.toString())
            assertEquals(TextRange(6), state.selection)
        }
    }

    @Test
    fun automaticSpacesAreNotStickyAfterNavigationOrInCode() {
        withList("1") { field, state ->
            field.performTextInput(")")
            field.performTextInput("А")
            field.key(Key.DirectionLeft)
            field.key(Key.DirectionRight)
            field.key(Key.DirectionLeft)
            field.performTextInput(" ")
            assertEquals("1)  А", state.text.toString())
        }
        withList("```kt\n1") { field, state ->
            field.performTextInput(")")
            assertEquals("```kt\n1)", state.text.toString())
            field.performTextInput(" ")
            assertEquals("```kt\n1) ", state.text.toString())
        }
        withList("Версия 3") { field, state ->
            field.performTextInput(".")
            field.performTextInput("14")
            assertEquals("Версия 3.14", state.text.toString())
        }
    }

    @Test
    fun openingThenLeavingInlineCodeKeepsStarsLiteral() {
        val source = "До `**x**` после"
        withList(source) { field, state ->
            assertEquals("До **x** после", field.layout().layoutInput.text.text)
            state.edit { selection = TextRange(source.indexOf('x')) }
            assertEquals(source, field.layout().layoutInput.text.text)
            state.edit { selection = TextRange(length) }
            assertEquals("До **x** после", field.layout().layoutInput.text.text)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun setextReparseDoesNotLoseTheOriginalMarkers() {
        val source = "**жирный**\n---\nПосле"
        withList(source, source.indexOf('\n')) { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("**жирный**\n\n---\nПосле", state.text.toString())
            field.key(Key.Backspace)
            assertEquals(source, state.text.toString())
            field.key(Key.Z, Key.CtrlLeft)
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(source, state.text.toString())
            assertTrue("После" in field.layout().layoutInput.text.text)
        }
    }
}

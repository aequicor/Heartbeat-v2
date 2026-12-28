package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerInlineCodeEditTest : ComposerListFixture() {
    @Test
    fun clickRemovesTheSurfaceAndFontOnlyFromTheEditedCode() {
        val source = "До `import kotlin.test.assertFailsWith` после `x y` конец"
        withList(source) { field, state ->
            assertTrue(field.shaded(" kotlin"))
            val initial = field.layout()
            val dot = initial.layoutInput.text.text.indexOf(".assert")
            field.performMouseInput { click(initial.getCursorRect(dot).center) }
            assertEquals(TextRange(source.indexOf(".assert")), state.selection)
            assertTrue("`import" in field.layout().layoutInput.text.text)
            assertFalse(field.shaded(" kotlin"))
            assertFalse(field.monospace("import"))
            assertTrue(field.shaded(" y"))
            assertTrue(field.monospace("x y"))
            field.performTextInput("X")
            assertEquals(source.replace(".assert", "X.assert"), state.text.toString())
            state.edit { selection = TextRange(length) }
            assertTrue(field.shaded(" kotlin"))
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun arrowsRevealOnlyInsideAndOutsideInsertionStaysOutside() {
        val source = "До `text` после"
        withList(source, source.indexOf('`')) { field, state ->
            field.key(Key.DirectionRight)
            assertEquals(TextRange(source.indexOf("text")), state.selection)
            assertFalse(field.monospace("text"))
            field.performTextInput("X")
            assertEquals("До `Xtext` после", state.text.toString())
        }
        withList(source, source.lastIndexOf('`') + 1) { field, state ->
            field.key(Key.DirectionLeft)
            assertEquals(TextRange(source.lastIndexOf('`')), state.selection)
            assertFalse(field.monospace("text"))
            field.key(Key.DirectionRight)
            assertTrue(field.monospace("text"))
            field.performTextInput("!")
            assertEquals("До `text`! после", state.text.toString())
        }
    }

    @Test
    fun selectionKeepsTheModeUntilItCollapses() {
        val source = "До `text` после"
        withList(source, source.indexOf('e')) { field, state ->
            repeat(2) { field.key(Key.DirectionRight, Key.ShiftLeft) }
            assertEquals("ex", source.substring(state.selection.min, state.selection.max))
            assertEquals(source, field.layout().layoutInput.text.text)
            assertFalse(field.monospace("text"))
            field.performTextInput("X")
            assertEquals("До `tXt` после", state.text.toString())
            state.edit { selection = TextRange(length) }
            assertTrue(field.monospace("tXt"))
        }
    }

    @Test
    fun nestedDoubleAndAdjacentCodeKeepTheirOwnBounds() {
        val source = "1) **`first`** и ``a`b`` после `second`"
        withList(source, source.indexOf("first") + 1) { field, state ->
            val initial = field.layout().layoutInput.text
            assertTrue("`first`" in initial.text)
            assertFalse(field.monospace("first"))
            val first = initial.text.indexOf("first")
            assertTrue(initial.spanStyles.any { it.item.fontWeight != null && first in it.start until it.end })
            assertTrue(field.monospace("a`b"))
            state.edit { selection = TextRange(source.indexOf("a`b") + 1) }
            assertTrue("``a`b``" in field.layout().layoutInput.text.text)
            assertTrue(field.monospace("first"))
            assertFalse(field.monospace("a`b"))
            assertTrue(field.monospace("second"))
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun anUnclosedSpanDoesNotStyleTheNextParagraphOrTheFence() {
        val source = "До `text\n\n```kt\nval answer = 42\n```"
        withList(source, source.indexOf("text") + 4) { field, state ->
            assertFalse(field.monospace("text"))
            field.performTextInput("`")
            state.edit { selection = TextRange(length) }
            assertTrue(field.monospace("text"))
            assertTrue(field.monospace("val"))
            state.edit { selection = TextRange(source.indexOf("text") + 2) }
            assertFalse(field.monospace("text"))
            assertTrue(field.monospace("val"))
        }
    }

    @Test
    fun adjacentSpansSwitchStylesWithoutAffectingTheListOrBoldText() {
        val source = "1) Сверить `versionName` и **тег** затем `second` конец"
        withList(source) { field, state ->
            val layout = field.layout()
            val center = layout.getBoundingBox(layout.layoutInput.text.text.indexOf("Name")).center
            field.performMouseInput { click(center) }
            assertFalse(field.monospace("versionName"))
            assertTrue(field.monospace("second"))
            val current = field.layout().layoutInput.text
            assertTrue(current.text.startsWith("1) Сверить `versionName` и тег"))
            val tag = current.text.indexOf("тег")
            assertTrue(current.spanStyles.any { it.item.fontWeight != null && tag in it.start until it.end })
            state.edit { selection = TextRange(source.indexOf("second") + 1) }
            assertTrue(field.monospace("versionName"))
            assertFalse(field.monospace("second"))
        }
    }

    @Test
    fun replacingTheLetterBetweenLiteralStarsNeverProducesBold() {
        val source = "До `**x**` после"
        withList(source) { field, state ->
            val offset = source.indexOf('x')
            state.edit { selection = TextRange(offset) }
            assertFalse(field.monospace("**x**"))
            state.edit { selection = TextRange(offset, offset + 1) }
            field.performTextInput("Ж")
            assertEquals("До `**Ж**` после", state.text.toString())
            state.edit { selection = TextRange(length) }
            val visible = field.layout().layoutInput.text
            assertEquals("До **Ж** после", visible.text)
            assertFalse(visible.spanStyles.any { it.item.fontWeight != null })
            assertTrue(field.monospace("**Ж**"))
        }
    }

    private fun SemanticsNodeInteraction.shaded(text: String): Boolean {
        val layout = layout()
        val pixel = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(text)).center
        return captureToImage().toPixelMap()[pixel.x.toInt(), pixel.y.toInt()] == MessageRichInk.codeBackground
    }

    private fun SemanticsNodeInteraction.monospace(text: String): Boolean {
        val input = layout().layoutInput.text
        val offset = input.text.indexOf(text)
        return input.spanStyles.any { offset in it.start until it.end && it.item.fontFamily != null }
    }
}

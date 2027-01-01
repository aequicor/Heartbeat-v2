package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ru.aequicor.uikit.theme.Aurora

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerCodeSelectionTest {

    @Test
    fun shiftSelectionUsesTheSameRowsAsTheHeaderCaret() = withCaret { field, state, caretColor ->
        val caret = field.inkRows(caretColor)
        field.performKeyInput {
            keyDown(Key.ShiftLeft)
            repeat(3) { pressKey(Key.DirectionLeft) }
            keyUp(Key.ShiftLeft)
        }
        assertEquals(TextRange(3, 0), state.selection)
        assertEquals(caret, field.inkRows(Color.Magenta))
    }

    @Test
    fun draggingAcrossTheLabelKeepsTheHeaderPaddingClear() = withCaret { field, state, caretColor ->
        val caret = field.inkRows(caretColor)
        val layout = field.layout()
        val first = layout.getCursorRect(0).center
        val last = layout.getCursorRect(Source.indexOf('\n')).center
        field.performMouseInput {
            moveTo(first)
            press()
            moveTo(last)
            release()
        }
        assertEquals(TextRange(0, Source.indexOf('\n')), state.selection)
        assertEquals(caret, field.inkRows(Color.Magenta))
    }

    @Test
    fun selectingAcrossTheHeaderDoesNotFillTheDividerOrLineNumbers() = withCaret { field, state, caretColor ->
        val header = field.inkRows(caretColor)
        val code = Source.indexOf("import")
        state.edit { selection = TextRange(code + 2) }
        val body = field.inkRows(caretColor)
        val end = code + "import".length
        for (range in listOf(TextRange(1, end), TextRange(end, 1))) {
            state.edit { selection = range }
            val rows = field.inkRows(Color.Magenta)
            assertEquals(header + body, rows)
            val pixels = field.captureToImage().toPixelMap()
            val left = field.layout().getLineLeft(1).toInt()
            assertTrue(body.none { y -> (0 until left).any { x -> pixels[x, y].toArgb() == Color.Magenta.toArgb() } })
        }
    }

    @Test
    fun selectionTracksAScrolledHeaderAtNormalDensity() = withCaret(
        prefix = "Строка выше\n".repeat(22), scale = 1f,
    ) { field, state, caretColor ->
        val caret = field.inkRows(caretColor)
        field.performKeyInput {
            keyDown(Key.ShiftLeft)
            keyDown(Key.MetaLeft)
            pressKey(Key.DirectionLeft)
            keyUp(Key.MetaLeft)
            keyUp(Key.ShiftLeft)
        }
        assertEquals("```", state.text.substring(state.selection.min, state.selection.max))
        assertEquals(caret, field.inkRows(Color.Magenta))
    }

    @Test
    fun selectedCodeBreaksUseOneCellEach() = verifyCodeBreaks("\n")

    @Test
    fun selectedCrlfUsesTheSameWidthAsOneLineFeed() = verifyCodeBreaks("\r\n")

    private fun verifyCodeBreaks(separator: String) {
        val text = listOf("```kotlin", "import a.B", "", "class Test", "```").joinToString(separator)
        val start = text.indexOf("import")
        val end = text.indexOf(" Test")
        withCode(source = text) { field, state ->
            val layout = field.layout()
            val cell = layout.getBoundingBox(start).width
            val x = layout.getLineLeft(2)
            val edge = layout.getLineRight(1)
            val y = layout.getCursorRect(text.indexOf("class") - separator.length).center.y.toInt()
            val afterImport = layout.getCursorRect(start).center.y.toInt()
            val afterClass = layout.getCursorRect(end).center
            for (selection in listOf(TextRange(start, end), TextRange(end, start))) {
                state.edit { this.selection = selection }
                val pixels = field.captureToImage().toPixelMap()
                fun selected(px: Float, py: Int) = pixels[px.toInt(), py].toArgb() == Color.Magenta.toArgb()
                assertTrue(selected(edge + cell / 2, afterImport), "Missing cell after the selected import")
                assertTrue(!selected(edge + cell * 1.5f, afterImport))
                assertTrue(selected(x + cell / 2, y), "Missing cell on the empty line")
                assertTrue(!selected(x + cell * 1.5f, y))
                assertTrue((0 until x.toInt()).none { selected(it.toFloat(), y) })
                assertTrue(!selected(afterClass.x + cell / 2, afterClass.y.toInt()))
            }
        }
    }

    @Test
    fun aSingleShortcutHighlightsTheBlankLinesAndTheNextWordInPlainText() {
        val source = "До\n\n\nПосле слова"
        withCode(source = source) { field, state ->
            state.edit { selection = TextRange(0, source.indexOf('\n')) }
            field.performKeyInput {
                keyDown(Key.MetaLeft)
                keyDown(Key.ShiftLeft)
                pressKey(Key.DirectionRight)
                keyUp(Key.ShiftLeft)
                keyUp(Key.MetaLeft)
            }
            assertEquals(TextRange(0, source.indexOf(' ')), state.selection)
            val pixels = field.captureToImage().toPixelMap()
            val layout = field.layout()
            for (line in 1..2) {
                val y = layout.getCursorRect(layout.getLineStart(line)).center.y.toInt()
                assertEquals(Color.Magenta, pixels[1, y])
            }
        }
    }

    @Test
    fun draggingBackwardsAcrossAnEmptyCodeLineOnlySelectsItsRealBreak() {
        val source = "```kt\nabc\n\ndef\n```"
        withCode(source = source) { field, state ->
            val layout = field.layout()
            val start = source.indexOf("abc")
            val end = source.indexOf("def") + 3
            val first = layout.getCursorRect(start).center
            val last = layout.getCursorRect(end).center
            field.performMouseInput { moveTo(last); press(); moveTo(first); release() }
            assertEquals(TextRange(end, start), state.selection)
            val pixels = field.captureToImage().toPixelMap()
            val y = layout.getCursorRect(source.indexOf("\n\n") + 1).center.y.toInt()
            assertEquals(Color.Magenta, pixels[first.x.toInt() + 2, y])
            assertTrue(pixels[last.x.toInt() + 2, last.y.toInt()] != Color.Magenta)
        }
    }

    @Test
    fun softWrapDoesNotAddASelectedCell() {
        val text = "```kt\n" + "a".repeat(23) + " " + "b".repeat(24) + "\n```"
        val start = text.indexOf('a')
        withCode(source = text) { field, state ->
            state.edit { selection = TextRange(start, text.lastIndexOf('b') + 1) }
            val layout = field.layout()
            val line = layout.getLineForOffset(start)
            val next = layout.getLineStart(line + 1)
            assertEquals(text.indexOf('b'), next)
            val space = layout.getBoundingBox(next - 1)
            val pixels = field.captureToImage().toPixelMap()
            val x = (space.right + space.width / 2).toInt()
            assertTrue(pixels[x, space.center.y.toInt()] != Color.Magenta)
        }
    }

    private fun withCode(
        source: String = Source,
        prefix: String = "",
        scale: Float = 2f,
        verify: (SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = renderCode(source, prefix, scale, HbAppearance.System) { field, state, _ -> verify(field, state) }

    private fun withCaret(
        prefix: String = "",
        scale: Float = 2f,
        verify: (SemanticsNodeInteraction, TextFieldState, Color) -> Unit,
    ) {
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            renderCode(Source, prefix, scale, appearance, verify)
        }
    }

    private fun renderCode(
        source: String,
        prefix: String,
        scale: Float,
        appearance: HbAppearance,
        verify: (SemanticsNodeInteraction, TextFieldState, Color) -> Unit,
    ) = runDesktopComposeUiTest(800, 500) {
        val state = TextFieldState(prefix + source, TextRange(prefix.length + 3))
        var caretColor = Color.Unspecified
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(scale), LocalCursorBlinkEnabled provides false) {
                HbTheme(appearance = appearance, fontFamily = HbAuroraFont()) {
                    caretColor = Aurora.colors.primary
                    val colors = TextSelectionColors(handleColor = Color.Magenta, backgroundColor = Color.Magenta)
                    CompositionLocalProvider(LocalTextSelectionColors provides colors) {
                        AuroraMarkdownField(
                            state, {}, touch = false, canSend = true, maxTextHeight = 210.dp, focused = true,
                            referenceDraftId = "test", referenceProjectId = null, references = null, onAction = {},
                            modifier = Modifier.width(350.dp),
                        )
                    }
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state, caretColor)
        assertEquals(prefix + source, state.text.toString())
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private fun SemanticsNodeInteraction.inkRows(color: Color): List<Int> {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.height).filter { y ->
            (0 until pixels.width).any { x ->
                val pixel = pixels[x, y]
                // At 1x the three antialiased ticks cover every pixel in one row of the fill.
                pixel.toArgb() == color.toArgb() ||
                    (color == Color.Magenta && pixel.red > .9f && pixel.green < .1f && pixel.blue > .9f)
            }
        }.also { assertTrue(it.isNotEmpty()) }
    }

    private companion object {
        const val Source = "```kotlin\nimport kotlin.math.PI\nval n = 1\n```\nПосле"
    }
}

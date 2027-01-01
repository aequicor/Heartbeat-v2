package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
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
internal class ComposerCaretAndScrollbarTest {

    @Test
    fun headerCaretFitsTheLabelAndFollowsTheArrowKeys() {
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) verifyHeader(appearance)
    }

    private fun verifyHeader(appearance: HbAppearance) = runDesktopComposeUiTest(800, 440) {
        val source = "```авав\nimport kotlin.math.PI\n```"
        val state = TextFieldState(source, TextRange(5))
        var normalHeight = 0f
        var caretColor = Color.Unspecified
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f), LocalCursorBlinkEnabled provides false) {
                HbTheme(appearance = appearance, fontFamily = HbAuroraFont()) {
                    caretColor = Aurora.colors.primary
                    normalHeight = with(LocalDensity.current) { auroraTimestampStyle().lineHeight.toPx() }
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 180.dp, focused = true,
                        referenceDraftId = "test", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(350.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val layout = field.layout()
        val firstCode = layout.getBoundingBox(source.indexOf("import"))
        val rows = field.caretRows(caretColor)
        field.performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(TextRange(6), state.selection)
        val moved = field.caretRows(caretColor)
        field.performKeyInput { pressKey(Key.DirectionDown) }
        assertTrue(state.selection.end in source.indexOf("import") until source.lastIndexOf('\n'))
        assertEquals(firstCode, field.layout().getBoundingBox(source.indexOf("import")))
        val body = field.caretRows(caretColor)
        assertTrue(body.first >= firstCode.top - 1)
        assertEquals(normalHeight, (rows.last - rows.first + 1).toFloat(), 2f)
        assertEquals(rows, moved)
        assertTrue(layout.getLineBaseline(0).toInt() in rows)
    }

    @Test
    fun scrollbarOnlyAppearsWhenTheDraftOverflows() = verifyScrollbar(20)

    @Test
    fun scrollbarReachesBothEndsOfAVirtualizedDraft() = verifyScrollbar(180)

    private fun verifyScrollbar(count: Int) {
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) verifyScrollbar(count, appearance)
    }

    private fun verifyScrollbar(count: Int, appearance: HbAppearance) = runDesktopComposeUiTest(510, 240) {
        val state = TextFieldState("Коротко\n")
        var caretColor = Color.Unspecified
        setContent {
            CompositionLocalProvider(LocalCursorBlinkEnabled provides false) {
                HbTheme(appearance = appearance) {
                    caretColor = Aurora.colors.primary
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 140.dp, focused = true,
                        referenceDraftId = "test", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(480.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val bar = onNodeWithContentDescription("Прокрутка сообщения")
        bar.assertDoesNotExist()
        field.performTextInput((1..count).joinToString("\n") { "Строка $it" })
        val before = state.selection
        val text = state.text.toString()
        bar.assertExists()
        fun progress() = bar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(1f, progress(), .01f)
        assertTrue(bar.fetchSemanticsNode().boundsInRoot.left >= field.fetchSemanticsNode().boundsInRoot.right)
        bar.performMouseInput {
            moveTo(Offset(center.x, height - 12f))
            press()
            moveTo(Offset(center.x, 0f))
            release()
        }
        field.assertIsFocused()
        assertEquals(0f, progress(), .01f)
        assertTrue("Коротко" in field.layout().layoutInput.text.text)
        field.performMouseInput { moveTo(center); scroll(2f) }
        assertTrue(progress() > 0f)
        field.performMouseInput { moveTo(center); scroll(-5f) }
        assertEquals(0f, progress(), .01f)
        bar.performMouseInput {
            moveTo(Offset(center.x, 10f))
            press()
            moveTo(Offset(center.x, height - 1f))
            release()
        }
        assertEquals(1f, progress(), .01f)
        assertTrue("Строка $count" in field.layout().layoutInput.text.text)
        assertEquals(before, state.selection)
        assertEquals(text, state.text.toString())
        field.caretRows(caretColor)
        state.edit { replace(0, length, "Мало") }
        bar.assertDoesNotExist()
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private fun SemanticsNodeInteraction.caretRows(caretColor: Color): IntRange {
        val pixels = captureToImage().toPixelMap()
        val rows = (0 until pixels.height).filter { y ->
            (0 until pixels.width).any { x -> pixels[x, y].toArgb() == caretColor.toArgb() }
        }
        assertTrue(rows.isNotEmpty(), "Missing caret in $caretColor")
        return rows.first()..rows.last()
    }
}

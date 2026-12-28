package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerMarkerSelectionTest {

    @Test
    fun clickBeforeFirstLetterFromTheLeft() = clickWordEdge(fromLeft = true, atStart = true)

    @Test
    fun clickBeforeFirstLetterFromTheRight() = clickWordEdge(fromLeft = false, atStart = true)

    @Test
    fun clickAfterLastLetterFromTheLeft() = clickWordEdge(fromLeft = true, atStart = false)

    @Test
    fun clickAfterLastLetterFromTheRight() = clickWordEdge(fromLeft = false, atStart = false)

    private fun clickWordEdge(fromLeft: Boolean, atStart: Boolean) = withField("До **слова** после", fromLeft) {
        field, state, point ->
        val edge = if (atStart) 0 else "слова".length
        field.performMouseInput { click(point("слова", edge)) }
        assertEquals(TextRange(state.text.indexOf("слова") + edge), state.selection)
        field.performTextInput("Х")
        assertEquals(if (atStart) "До **Хслова** после" else "До **словаХ** после", state.text.toString())
    }

    @Test
    fun dragFromFormattedWordThroughFollowingText() = withField("До **слова** после") { field, state, point ->
        field.performMouseInput {
            moveTo(point("слова", 0))
            press()
            moveTo(point("после", "после".length))
            release()
        }
        field.performTextInput("замены")
        assertEquals("До замены", state.text.toString())
    }

    @Test
    fun dragFromEndOfLinkThroughPrecedingText() = withField("До [слова](https://example.org) после") {
        field, state, point ->
        field.performMouseInput {
            moveTo(point("слова", "слова".length))
            press()
            moveTo(point("До", 0))
            release()
        }
        field.performTextInput("Сразу")
        assertEquals("Сразу после", state.text.toString())
    }

    @Test
    fun dragOnlyTheLabelPreservesItsAddress() = withField("До [слова](https://example.org) после") {
        field, state, point ->
        field.performMouseInput {
            moveTo(point("слова", 0))
            press()
            moveTo(point("слова", "слова".length))
            release()
        }
        field.performTextInput("ссылки")
        assertEquals("До [ссылки](https://example.org) после", state.text.toString())
    }

    @Test
    fun paragraphShortcutsStopAtBothFences() = verifyParagraphNavigation("\n")

    @Test
    fun paragraphShortcutsTreatCrlfAsOneBreak() = verifyParagraphNavigation("\r\n")

    private fun verifyParagraphNavigation(separator: String) {
        val source = listOf("До", "```kt", "val x = 1", "```", "После").joinToString(separator)
        withField(source, fromLeft = true) { field, state, _ ->
            fun move(key: Key, expected: TextRange, extend: Boolean = false) {
                val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.AltLeft else Key.CtrlLeft
                field.performKeyInput {
                    keyDown(modifier)
                    if (extend) keyDown(Key.ShiftLeft)
                    pressKey(key)
                    if (extend) keyUp(Key.ShiftLeft)
                    keyUp(modifier)
                }
                assertEquals(expected, state.selection)
            }
            val openingStart = source.indexOf("```kt")
            val openingEnd = openingStart + "```kt".length
            val bodyEnd = source.indexOf("val") + "val x = 1".length
            val closingEnd = source.lastIndexOf("```") + "```".length
            move(Key.DirectionDown, TextRange("До".length))
            move(Key.DirectionDown, TextRange(openingEnd))
            move(Key.DirectionDown, TextRange(openingEnd, bodyEnd), extend = true)
            move(Key.DirectionDown, TextRange(openingEnd, closingEnd), extend = true)
            move(Key.DirectionUp, TextRange(openingStart))
            move(Key.DirectionUp, TextRange(openingStart, 0), extend = true)
            assertEquals(source, state.text.toString())
        }
    }

    private fun withField(
        source: String,
        fromLeft: Boolean = false,
        verify: (SemanticsNodeInteraction, TextFieldState, (String, Int) -> Offset) -> Unit,
    ) = runDesktopComposeUiTest(900, 480) {
        val state = TextFieldState(source, TextRange(if (fromLeft) 0 else source.length))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                    referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val layouts = mutableListOf<TextLayoutResult>()
        field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        val layout = layouts.single()
        val preview = layout.layoutInput.text.text
        verify(field, state) { word, offset ->
            assertEquals("До слова после", preview)
            layout.getCursorRect(preview.indexOf(word) + offset).center
        }
    }
}

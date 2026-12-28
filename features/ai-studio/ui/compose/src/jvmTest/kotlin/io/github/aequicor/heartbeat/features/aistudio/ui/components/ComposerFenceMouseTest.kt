package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerFenceMouseTest {

    @Test
    fun doubleClickOnAnyOpeningTickSelectsTheThreeTicks() = checkFence(Complete)

    @Test
    fun doubleClickOnAnyClosingTickLeavesTheFollowingLineAlone() = checkFence(Complete, closing = true)

    @Test
    fun doubleClickOnAnUnfinishedBlockSelectsTheOpeningTicks() = checkFence("$Header\nval n = 42")

    @Test
    fun doubleClickWhileTypingTheFirstLineSelectsTheOpeningTicks() = checkFence(Header)

    @Test
    fun doubleClickOnLanguageInPreviewReplacesOnlyTheLanguage() = withField(Complete, Complete.length) { field, state ->
        val layout = field.layout()
        val point = layout.getBoundingBox(layout.layoutInput.text.text.indexOf("kotlin")).center
        field.performMouseInput { doubleClick(point) }
        val start = Complete.indexOf("kotlin")
        assertEquals(TextRange(start, start + "kotlin".length), state.selection)
        field.performTextInput("java")
        assertEquals(Complete.replace("kotlin", "java"), state.text.toString())
    }

    @Test
    fun shiftClickExtendsTheSelectionByCharacterInsideTheFence() = withField(Complete) { field, state ->
        val layout = field.layout()
        val firstTick = layout.layoutInput.text.text.indexOf(Ticks)
        val start = layout.getCursorRect(firstTick + 1).center
        val end = layout.getCursorRect(firstTick + 2).center
        field.performMouseInput { click(start) }
        field.performKeyInput { keyDown(Key.ShiftLeft) }
        field.performMouseInput { click(end) }
        field.performKeyInput { keyUp(Key.ShiftLeft) }
        val marker = Complete.indexOf(Ticks)
        assertEquals(TextRange(marker + 1, marker + 2), state.selection)
    }

    @Test
    fun scrolledDraftKeepsTheLastTickSeparateFromTheLanguage() {
        val source = "Строка\n".repeat(26) + Complete.substringBefore("\nПосле")
        withField(source, source.length) { field, state ->
            field.performMouseInput { moveTo(center); scroll(60f) }
            val layout = field.layout()
            val offset = layout.layoutInput.text.text.indexOf(Ticks)
            val scroll = layout.size.height - field.fetchSemanticsNode().boundsInRoot.height
            assertTrue(scroll > 0f)
            val tick = layout.getBoundingBox(offset + 2)
            val point = tick.center.copy(x = tick.left + tick.width * .75f, y = tick.center.y - scroll)
            field.performMouseInput { doubleClick(point) }
            val marker = source.indexOf(Ticks)
            assertEquals(TextRange(marker, marker + Ticks.length), state.selection)
        }
    }

    @Test
    fun clickingAndDraggingWithinTicksStillUsesIndividualCharacters() = withField(Complete) { field, state ->
        val layout = field.layout()
        val firstTick = layout.layoutInput.text.text.indexOf(Ticks)
        val source = Complete.indexOf(Ticks)
        val start = layout.getCursorRect(firstTick + 1).center
        val end = layout.getCursorRect(firstTick + 2).center
        field.performMouseInput { click(start) }
        assertEquals(TextRange(source + 1), state.selection)
        field.performMouseInput {
            advanceEventTime(1_000)
            moveTo(start)
            press()
            moveTo(end)
            release()
        }
        assertEquals(TextRange(source + 1, source + 2), state.selection)
        assertEquals(layout.getCursorRect(firstTick + 2), field.layout().getCursorRect(firstTick + 2))
    }

    private fun checkFence(source: String, closing: Boolean = false) = withField(source) { field, state ->
        fun ticks(text: String) = if (closing) text.lastIndexOf(Ticks) else text.indexOf(Ticks)
        val layout = field.layout()
        val offset = ticks(layout.layoutInput.text.text)
        val expected = TextRange(ticks(source), ticks(source) + Ticks.length)
        val selected = Ticks.indices.map { index ->
            val glyph = layout.getBoundingBox(offset + index)
            val point = glyph.center.copy(x = glyph.left + glyph.width * .75f)
            field.performMouseInput {
                advanceEventTime(1_000)
                doubleClick(point)
            }
            assertEquals(glyph, field.layout().getBoundingBox(offset + index))
            state.selection
        }
        assertEquals(List(Ticks.length) { expected }, selected)
        assertEquals(source, state.text.toString())
    }

    private fun withField(
        source: String,
        caret: Int = source.indexOf(Ticks) + 1,
        verify: (SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(800, 480) {
        val state = TextFieldState(source, TextRange(caret))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 360.dp, focused = true,
                    referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private companion object {
        const val Ticks = "```"
        const val Header = "**До**\n${Ticks}kotlin"
        const val Complete = "$Header\nval n = 42\n$Ticks\nПосле"
    }
}

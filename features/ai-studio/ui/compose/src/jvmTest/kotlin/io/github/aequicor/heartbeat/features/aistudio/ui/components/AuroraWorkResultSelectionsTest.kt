package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraWorkResultSelectionsTest {

    @Test
    fun holdsTheExactSelectedOccurrenceInPlaceUntilSelectionClears() = runDesktopComposeUiTest(600, 400) {
        val source = "The first fragment and the second fragment."
        val time = "13:48"
        val step = Step("step", "Working", "", StepStatus.Current, result = source)
        val reply = mutableStateOf(Reply("reply", time, steps = listOf(step)))
        val selectionColors = TextSelectionColors(handleColor = Color.Magenta, backgroundColor = Color.Magenta)
        setContent {
            HbTheme {
                CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                    AuroraAgentMessage(
                        reply.value, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                        touch = false, onAction = {},
                    )
                }
            }
        }
        val text = onNodeWithText(source, useUnmergedTree = true)
        val timestamp = onNodeWithText(time, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val first = layout.getBoundingBox(source.indexOf("fragment") + 1)
        val second = layout.getBoundingBox(source.lastIndexOf("fragment") + 1)
        text.performMouseInput { doubleClick(second.center) }
        val original = text.fetchSemanticsNode().boundsInRoot
        val selected = text.captureToImage().toPixelMap()
        assertEquals(0, selected.selectionPixels(first))
        assertTrue(selected.selectionPixels(second) > 0)

        mainClock.autoAdvance = false
        runOnIdle {
            reply.value = reply.value.copy(
                steps = listOf(step.copy(status = StepStatus.Done, result = null)),
                text = source,
                status = ReplyStatus.Completed,
            )
        }
        repeat(8) {
            mainClock.advanceTimeByFrame()
            timestamp.assertDoesNotExist()
            assertEquals(original, text.fetchSemanticsNode().boundsInRoot)
            val pixels = text.captureToImage().toPixelMap()
            assertEquals(0, pixels.selectionPixels(first))
            assertEquals(selected.selectionPixels(second), pixels.selectionPixels(second))
        }
        mainClock.autoAdvance = true

        text.performMouseInput { click(first.center) }
        timestamp.assertExists()
        val finalPixels = text.captureToImage().toPixelMap()
        assertEquals(0, finalPixels.selectionPixels(first))
        assertEquals(0, finalPixels.selectionPixels(second))
    }

    private fun PixelMap.selectionPixels(rect: Rect): Int {
        var selected = 0
        for (y in rect.top.toInt().coerceAtLeast(0) until rect.bottom.toInt().coerceAtMost(height)) {
            for (x in rect.left.toInt().coerceAtLeast(0) until rect.right.toInt().coerceAtMost(width)) {
                if (this[x, y] == Color.Magenta) selected++
            }
        }
        return selected
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal // Pixel thresholds in this reference are calibrated for the light palette.
class AuroraCodeLineNumbersTest {

    @Test
    fun numbersEveryLineOfAReplyCodeBlockOnItsOwnBaseline() = runDesktopComposeUiTest(800, 600) {
        val code = "first()\nsecond()\nthird()"
        val reply = Reply("reply", "12:59", text = "Result\n\n```kotlin\n$code\n```", status = ReplyStatus.Completed)
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Reduced) {
                AuroraAgentMessage(
                    reply, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                    touch = false, onAction = {}, modifier = Modifier.width(720.dp),
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(code, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        val numbers = onNodeWithText("1\n2\n3", useUnmergedTree = true)
        val body = onNodeWithText(code, useUnmergedTree = true)
        val numberBounds = numbers.fetchSemanticsNode().boundsInRoot
        val bodyBounds = body.fetchSemanticsNode().boundsInRoot
        assertTrue(numberBounds.right <= bodyBounds.left, "The gutter must stay left of the code")
        assertTrue(bodyBounds.left - numberBounds.right < 24f, "The gutter must not drift away from the code")
        val numberLayout = numbers.textLayout()
        val bodyLayout = body.textLayout()
        repeat(3) { line ->
            assertEquals(
                bodyBounds.top + bodyLayout.getLineBaseline(line),
                numberBounds.top + numberLayout.getLineBaseline(line),
                1f,
                "Baseline of line ${line + 1}",
            )
        }
    }

    @Test
    fun keepsTheGutterOutOfTheCodeText() = runDesktopComposeUiTest(800, 600) {
        val code = "alpha()\nbeta()"
        val reply = Reply("reply", "12:59", text = "Result\n\n```kotlin\n$code\n```", status = ReplyStatus.Completed)
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Reduced) {
                AuroraAgentMessage(
                    reply, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                    touch = false, onAction = {}, modifier = Modifier.width(720.dp),
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(code, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        assertEquals(1, onAllNodesWithText(code, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithText("1\n2", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun marksEveryFoldedLineAndLeavesTheFinalLineAlone() = runDesktopComposeUiTest(800, 600) {
        val folded = buildString { repeat(30) { append("word ") } }
        val tail = "short()"
        val reply = Reply("reply", "12:59", text = "```kotlin\n$folded\n$tail\n```", status = ReplyStatus.Completed)
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Reduced) {
                AuroraAgentMessage(
                    reply, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                    touch = false, onAction = {}, modifier = Modifier.width(720.dp),
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("$folded\n$tail", useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        onNodeWithContentDescription("Перенос строк").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(folded, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        val pixels = onRoot().captureToImage().toPixelMap()
        val foldedNode = onNodeWithText(folded, useUnmergedTree = true)
        val foldedLayout = foldedNode.textLayout()
        assertTrue(foldedLayout.lineCount > 1, "The long line must fold")
        assertTrue(hasFoldMarker(pixels, foldedNode, foldedLayout, 0), "A folded line must show the marker")
        val glyphEnd = foldedLayout.getBoundingBox(foldedLayout.getLineEnd(0, visibleEnd = true) - 1).right
        val foldEnd = foldedLayout.getBoundingBox(foldedLayout.getLineEnd(0) - 1).right
        assertTrue(foldEnd - glyphEnd > 1f, "A folded space must stay visible as a gap before the marker")
        val tailNode = onNodeWithText(tail, useUnmergedTree = true)
        val tailLayout = tailNode.textLayout()
        assertEquals(1, tailLayout.lineCount)
        assertTrue(!hasFoldMarker(pixels, tailNode, tailLayout, 0), "The last line of a logical line must stay clean")
    }

    @Test
    fun drawsADividerRightOfTheLineNumberColumn() = runDesktopComposeUiTest(800, 600) {
        val code = "first()\nsecond()\nthird()"
        val reply = Reply("reply", "12:59", text = "```kotlin\n$code\n```", status = ReplyStatus.Completed)
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Reduced) {
                AuroraAgentMessage(
                    reply, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                    touch = false, onAction = {}, modifier = Modifier.width(720.dp),
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(code, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        val pixels = onRoot().captureToImage().toPixelMap()
        val numbers = onNodeWithText("1\n2\n3", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val body = onNodeWithText(code, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val divider = HbAuroraColors.WorkDivider.toArgb()
        repeat(12) { step ->
            val y = (body.top + 2f + (body.height - 4f) * step / 11f).roundToInt()
            val drawn = ((numbers.right - 6f).roundToInt()..(numbers.right + 6f).roundToInt()).any { x ->
                pixels[x, y].toArgb() == divider
            }
            assertTrue(drawn, "No gutter divider at row offset $step")
        }
    }

    @Test
    fun drawsComposerNumbersAndDividerLeftOfTheCode() = runDesktopComposeUiTest(960, 600) {
        val state = TextFieldState("BEFORE\n```kotlin\nfirst()\nsecond()\n```", TextRange(0))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, fontFamily = HbAuroraFont()) {
                    AuroraMarkdownField(
                        state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(410.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        val layout = field.textLayout()
        val display = layout.layoutInput.text.text
        val first = layout.getLineForOffset(display.indexOf("first()"))
        val last = layout.getLineForOffset(display.indexOf("second()"))
        assertEquals("first()", display.substring(layout.getLineStart(first), layout.getLineEnd(first)).trim())
        val origin = field.fetchSemanticsNode().boundsInRoot
        val pixels = onRoot().captureToImage().toPixelMap()
        val surface = HbAuroraColors.WorkHover.toArgb()
        val divider = HbAuroraColors.WorkDivider.toArgb()
        val edge = (origin.left + layout.getLineLeft(first) - 5f).roundToInt()
        for (line in first..last) {
            val top = (origin.top + layout.getLineTop(line)).roundToInt() + 2
            val bottom = (origin.top + layout.getLineBottom(line)).roundToInt() - 2
            assertTrue(
                (top..bottom).any { y -> ((edge - 2)..(edge + 2)).any { x -> pixels[x, y].toArgb() == divider } },
                "No composer gutter divider on line $line",
            )
            assertTrue(
                (top..bottom).any { y ->
                    ((edge - 16)..(edge - 6)).any { x -> pixels[x, y].toArgb() != surface }
                },
                "No number drawn in the margin for line $line",
            )
        }
        // The language is real selectable text in the band above the first code line.
        val header = first - 1
        assertEquals("kotlin", display.substring(layout.getLineStart(header), layout.getLineEnd(header)).trim())
        val row = (origin.top + layout.getLineTop(first)).roundToInt() - with(Density(2f)) {
            (HbAuroraLayout.FilePaneHeader + HbAuroraLayout.Stroke).roundToPx()
        }
        assertEquals(
            surface, pixels[(origin.left + 24f).roundToInt(), row].toArgb(),
            "The card must reach left of the number column",
        )
        assertEquals(
            surface, pixels[(origin.right - 24f).roundToInt(), row].toArgb(),
            "The card must reach right of the code text",
        )
    }

    @Test
    fun keepsFoldedComposerLinesAlignedWithTheCodeColumn() = runDesktopComposeUiTest(960, 600) {
        val folded = buildString { repeat(24) { append("word ") } }
        val state = TextFieldState("BEFORE\n```\n$folded\nshort()\n```", TextRange(0))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, fontFamily = HbAuroraFont()) {
                    AuroraMarkdownField(
                        state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(300.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        val layout = field.textLayout()
        val display = layout.layoutInput.text.text
        val line = layout.getLineForOffset(display.indexOf("word"))
        assertTrue(layout.getLineForOffset(display.indexOf("short()")) > line + 1, "The long line must fold")
        assertEquals(
            layout.getBoundingBox(layout.getLineStart(line)).left,
            layout.getBoundingBox(layout.getLineStart(line + 1)).left,
            1f,
            "A folded line must start in the same column as the code",
        )
    }

    @Test
    fun previewMarksAFoldedComposerCodeLine() = runDesktopComposeUiTest(960, 600) {
        val folded = buildString { repeat(24) { append("word ") } }
        val state = TextFieldState("BEFORE\n```\n$folded\nshort()\n```", TextRange(0))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, fontFamily = HbAuroraFont()) {
                    AuroraMarkdownField(
                        state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(300.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        val layout = field.textLayout()
        val display = layout.layoutInput.text.text
        val foldedLine = layout.getLineForOffset(display.indexOf("word"))
        val tailLine = layout.getLineForOffset(display.indexOf("short()"))
        assertTrue(tailLine > foldedLine + 1, "The long code line must fold: $display")
        assertEquals(' ', display[layout.getLineEnd(foldedLine) - 1], "The fold must happen on a space")
        val pixels = onRoot().captureToImage().toPixelMap()
        assertTrue(composerMarkerInk(pixels, field, layout, foldedLine), "A folded composer line needs the marker")
        assertTrue(!composerMarkerInk(pixels, field, layout, tailLine), "The final code line must stay clean")
    }

    @Test
    fun previewMarksOnlyTheLinesThatActuallyFold() = runDesktopComposeUiTest(960, 600) {
        val state = TextFieldState("BEFORE\n```\nfirst()\nsecond()\nshort()\n```", TextRange(0))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, fontFamily = HbAuroraFont()) {
                    AuroraMarkdownField(
                        state, onSend = {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                        referenceDraftId = "probe", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(410.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        val layout = field.textLayout()
        val display = layout.layoutInput.text.text
        val pixels = onRoot().captureToImage().toPixelMap()
        val first = layout.getLineForOffset(display.indexOf("first()"))
        val last = layout.getLineForOffset(display.indexOf("short()"))
        assertTrue(last > first, "The block must hold several code lines: <$display>")
        for (line in first until last) {
            assertTrue(!composerMarkerInk(pixels, field, layout, line), "Marker drawn on the unfolded line $line")
        }
    }

    private fun composerMarkerInk(
        pixels: PixelMap,
        field: SemanticsNodeInteraction,
        layout: TextLayoutResult,
        line: Int,
    ): Boolean {
        val origin = field.fetchSemanticsNode().boundsInRoot
        val last = layout.getLineEnd(line) - 1
        val start = (origin.left + layout.getBoundingBox(last).right + 2f).roundToInt()
        val top = (origin.top + layout.getLineTop(line)).roundToInt() + 2
        val bottom = (origin.top + layout.getLineBottom(line)).roundToInt() - 2
        val surface = HbAuroraColors.WorkHover.toArgb()
        val rule = HbAuroraColors.WorkDivider.toArgb()
        for (y in top..bottom) {
            for (x in start until start + 12) {
                val argb = pixels[x, y].toArgb()
                if (argb != surface && argb != rule) return true
            }
        }
        return false
    }

    private fun hasFoldMarker(
        pixels: PixelMap,
        node: SemanticsNodeInteraction,
        layout: TextLayoutResult,
        line: Int,
    ): Boolean {
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val start = (bounds.left + layout.getBoundingBox(layout.getLineEnd(line) - 1).right + 2f).roundToInt()
        val top = (bounds.top + layout.getLineTop(line)).roundToInt() + 2
        val bottom = (bounds.top + layout.getLineBottom(line)).roundToInt() - 2
        val surface = HbAuroraColors.WorkHover.toArgb()
        for (y in top..bottom) {
            for (x in start until start + 9) {
                if (pixels[x, y].toArgb() != surface) return true
            }
        }
        return false
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }
}

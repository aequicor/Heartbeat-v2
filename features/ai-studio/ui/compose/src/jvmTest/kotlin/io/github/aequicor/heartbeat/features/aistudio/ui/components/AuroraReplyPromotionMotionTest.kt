package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json

@OptIn(ExperimentalTestApi::class)
internal // Pixel thresholds in this reference are calibrated for the light palette.
class AuroraReplyPromotionMotionTest {

    @Test
    fun movesVisibleMarkdownWithoutARestart() = verify(emptyList())

    @Test
    fun movesVisibleMarkdownWhileAddingAFile() = verify(listOf(File("report", "report.txt", "Text", "Details")))

    @Test
    fun usesTheWidthFreedByTheWorkTimeline() = verify(emptyList(), wraps = true)

    @Test
    fun keepsTheLastVisibleLineAndTimestampWhenPromotedAndReopened() = runDesktopComposeUiTest(920, 720) {
        val visible = "The output remains available after the stream stops.\nResult ready."
        val source = "$visible\n\n"
        val time = "12:59"
        val earlier = Step("first", "Preparing", "", StepStatus.Done, result = "Earlier work result.")
        val current = Step("last", "Finishing", "", StepStatus.Current, result = source)
        val working = Reply("reply", time, steps = listOf(earlier, current))
        val completed = working.copy(
            steps = listOf(earlier, current.copy(status = StepStatus.Done, result = null)),
            text = source, status = ReplyStatus.Completed,
        )
        val restored = Json.decodeFromString(Reply.serializer(), Json.encodeToString(Reply.serializer(), completed))
        val reply = mutableStateOf(working)
        val reopened = mutableStateOf(false)
        val live = MutableStateFlow(LiveText("reply"))
        val reflow = AuroraHistoryReflow(LazyListState())
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                Box(Modifier.width(780.dp)) {
                    if (reopened.value) {
                        AuroraHistory(
                            AiStudioScreenState(loading = false, messages = listOf(restored)), live,
                            rememberLazyListState(), touch = false, onAction = {}, padding = PaddingValues(0.dp),
                            readingWidth = 780.dp, viewportHeight = 720.dp,
                        )
                    } else {
                        AuroraAgentMessage(
                            reply.value, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                            touch = false, onAction = {}, liveText = live, reflow = reflow,
                        )
                    }
                }
            }
        }
        val body = onNodeWithText(visible, substring = true, useUnmergedTree = true)
        val timestamp = onNode(
            hasText(time) and SemanticsMatcher("visible bounds") { !it.boundsInRoot.isEmpty },
            useUnmergedTree = true,
        )
        fun bodyBounds(): Rect {
            val layout = body.textLayout()
            assertTrue(layout.layoutInput.text.text.startsWith(visible))
            val lastTextLine = layout.getLineForOffset(visible.lastIndex)
            assertEquals(1, lastTextLine)
            val bounds = body.fetchSemanticsNode().boundsInRoot
            assertEquals(layout.getLineBottom(lastTextLine).roundToInt(), bounds.height.roundToInt())
            return bounds
        }
        fun assertTimestampOnLastLine() {
            val bodyLayout = body.textLayout()
            val bodyTop = body.fetchSemanticsNode().boundsInRoot.top
            val timeBounds = timestamp.fetchSemanticsNode().boundsInRoot
            val timeBaseline = timeBounds.top + timestamp.textLayout().firstBaseline
            val lastTextLine = bodyLayout.getLineForOffset(visible.lastIndex)
            assertEquals(bodyTop + bodyLayout.getLineBaseline(lastTextLine), timeBaseline, .99f)
        }

        mainClock.advanceTimeBy(500)
        val start = bodyBounds()
        val height = start.height.roundToInt()
        timestamp.assertDoesNotExist()
        mainClock.autoAdvance = false
        try {
            runOnIdle {
                reflow.tail.newestChanged("reply", null, null, isReply = true, arrivedAfterOpening = true)
                reflow.tail.workTextShown("reply")
                reply.value = completed
            }
            repeat(20) { frame ->
                mainClock.advanceTimeByFrame()
                val bounds = bodyBounds()
                assertEquals(height, bounds.height.roundToInt(), "Text height on promotion frame $frame")
                if (frame == 0) assertEquals(start.top, bounds.top, 1f)
            }
        } finally {
            mainClock.autoAdvance = true
        }
        assertTimestampOnLastLine()

        runOnIdle { reopened.value = true }
        assertEquals(source, restored.text)
        assertEquals(height, bodyBounds().height.roundToInt())
        assertTimestampOnLastLine()
    }

    @Test
    fun completedReplyDoesNotReplayItsArrivalAfterSwitchingSections() = runDesktopComposeUiTest(920, 720) {
        val previous = Reply("previous", "12:58", text = "Previous reply", status = ReplyStatus.Completed)
        val answer = "The completed answer is visible in full after returning to the chat."
        val completed = Reply(
            "reply", "12:59", text = answer, status = ReplyStatus.Completed,
            steps = listOf(Step("work", "Checking", "", StepStatus.Done)),
        )
        val messages = mutableStateOf(listOf(previous))
        val sectionVisible = mutableStateOf(true)
        val tab = mutableIntStateOf(0)
        val live = MutableStateFlow(LiveText())
        lateinit var tail: AuroraTailFollow
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                key(tab.intValue) {
                    val list = rememberLazyListState()
                    val follow = remember(list) { AuroraTailFollow(list, messages.value.firstOrNull()?.id) }
                    if (sectionVisible.value) {
                        AuroraHistory(
                            AiStudioScreenState(loading = false, messages = messages.value),
                            live, list, touch = false, onAction = {}, padding = PaddingValues(0.dp),
                            readingWidth = 780.dp, viewportHeight = 720.dp, tailFollow = follow,
                        )
                    }
                    tail = follow
                }
            }
        }
        mainClock.autoAdvance = false
        try {
            runOnIdle { messages.value = listOf(completed, previous) }
            mainClock.advanceTimeBy(96)
            assertTrue(tail.revealsReply(completed.id), "The newly delivered reply starts its arrival")
            runOnIdle { sectionVisible.value = false }
            mainClock.advanceTimeByFrame()
            runOnIdle { sectionVisible.value = true }
            mainClock.advanceTimeBy(48)
            val body = onNodeWithText(answer, useUnmergedTree = true)
            val afterSectionSwitch = body.inkPixels()
            assertTrue(afterSectionSwitch > 0)
            assertFalse(tail.revealsReply(completed.id))

            runOnIdle { tab.intValue++ }
            mainClock.advanceTimeBy(48)
            assertFalse(tail.revealsReply(completed.id))
            assertEquals(afterSectionSwitch, body.inkPixels())
            mainClock.advanceTimeBy(1_000)
            assertEquals(afterSectionSwitch, body.inkPixels())
        } finally {
            mainClock.autoAdvance = true
        }
    }

    @Test
    fun keepsTheMeaningfulBlankLineInsideTheLastCodeBlock() = runDesktopComposeUiTest(800, 600) {
        val code = "first()\n\nlast()"
        val source = "Result\n\n```kotlin\n$code\n```\n\n"
        val reply = Reply("reply", "12:59", text = source, status = ReplyStatus.Completed)
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Reduced) {
                AuroraAgentMessage(
                    reply, expanded = false, expandedSteps = emptySet(), expandedEvents = emptySet(),
                    touch = false, onAction = {},
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(code, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        val layout = onNodeWithText(code, useUnmergedTree = true).textLayout()
        assertEquals(3, layout.lineCount)
        assertEquals(2, layout.getLineForOffset(code.indexOf("last()")))
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private fun SemanticsNodeInteraction.inkPixels(): Int {
        if (fetchSemanticsNode().boundsInRoot.isEmpty) return 0
        val pixels = captureToImage().toPixelMap()
        var ink = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val pixel = pixels[x, y]
            if (pixel.luminance() < .28f && pixel.alpha > .9f) ink++
        }
        return ink
    }

    private fun verify(artifacts: List<File>, wraps: Boolean = false) = runDesktopComposeUiTest(920, 720) {
        val heading = "Promotion heading"
        val short = "The text already visible remains fully readable while its work timeline contracts."
        val paragraph = if (wraps) "$short The available width increases after the tool timeline has closed." else short
        val source = "# $heading\n\n$paragraph"
        val earlier = Step("first", "Preparing", "", StepStatus.Done, result = "Earlier work result.\n\nMore work.")
        val current = Step("last", "Finishing", "", StepStatus.Current, result = source)
        val reply = mutableStateOf(Reply("reply", "12:59", steps = listOf(earlier, current)))
        val expanded = mutableStateOf(false)
        val live = MutableStateFlow(LiveText("reply"))
        val reflow = AuroraHistoryReflow(LazyListState())
        setContent {
            HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                Box(Modifier.width(780.dp)) {
                    AuroraAgentMessage(
                        reply.value, expanded = expanded.value, expandedSteps = emptySet(), expandedEvents = emptySet(),
                        touch = false, onAction = {}, liveText = live, reflow = reflow,
                    )
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(heading, useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        mainClock.advanceTimeBy(500)
        val node = onNodeWithText(heading, useUnmergedTree = true)
        val paragraphNode = onNodeWithText(paragraph, useUnmergedTree = true)
        fun sample(): Sample {
            val nodes = onAllNodesWithText(heading, useUnmergedTree = true).fetchSemanticsNodes()
            assertEquals(1, nodes.size, "Exactly one visible Markdown body")
            return Sample(nodes.single().boundsInRoot, paragraphNode.fetchSemanticsNode().boundsInRoot,
                node.inkPixels(), paragraphNode.inkPixels())
        }
        val start = sample()
        assertTrue(start.headingInk > 50 && start.paragraphInk > 50)
        mainClock.autoAdvance = false
        runOnIdle {
            reflow.tail.newestChanged("reply", null, null, isReply = true, arrivedAfterOpening = true)
            reflow.tail.workTextShown("reply")
            reply.value = reply.value.copy(
                steps = listOf(earlier, current.copy(status = StepStatus.Done, result = null)),
                text = source, artifacts = artifacts, status = ReplyStatus.Completed,
            )
        }
        val frames = List(28) {
            mainClock.advanceTimeByFrame()
            if (it == 0) runOnIdle {
                reflow.tail.observeReplyHeight("reply", 900, 400, hasAnswer = true, completedAnswer = true)
                assertFalse(reflow.tail.keepsReplyStart("reply"), "A previously visible body must not start a new sweep")
                assertFalse(reflow.tail.revealsReply("reply"))
            }
            sample()
        }
        assertEquals(start.heading.top, frames.first().heading.top, 1f)
        assertEquals(start.heading.left, frames.first().heading.left, 1f)
        assertTrue(frames.all { it.headingInk >= start.headingInk * .95 }, "Heading was clipped: $frames")
        assertTrue(frames.all { it.paragraphInk >= start.paragraphInk * .95 }, "Paragraph was clipped: $frames")
        assertTrue((listOf(start) + frames).zipWithNext().all { (a, b) -> b.heading.top <= a.heading.top + 1f })
        assertTrue(frames.last().heading.top < start.heading.top - 16)
        assertTrue(frames.last().heading.left < start.heading.left)
        if (wraps) {
            val fullWidth = frames.last().paragraph.width
            assertTrue(fullWidth > start.paragraph.width + 10)
            runOnIdle { expanded.value = true }
            mainClock.advanceTimeBy(500)
            assertEquals(fullWidth, sample().paragraph.width)
        }
        if (artifacts.isNotEmpty()) onNodeWithText(artifacts.single().name, useUnmergedTree = true).assertExists()
    }

    private data class Sample(val heading: Rect, val paragraph: Rect, val headingInk: Int, val paragraphInk: Int)
}

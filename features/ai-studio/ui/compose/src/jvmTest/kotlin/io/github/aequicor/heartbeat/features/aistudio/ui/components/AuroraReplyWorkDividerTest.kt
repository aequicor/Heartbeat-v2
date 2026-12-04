package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraReplyWorkDividerTest {

    @Test
    fun overlappingDisclosuresKeepTheDividerAtTheAnswerEdgeAtScaleOne() =
        verify(density = 1, motion = HbMotionPreference.Full)

    @Test
    fun overlappingDisclosuresKeepTheDividerAtTheAnswerEdgeAtScaleTwo() =
        verify(density = 2, motion = HbMotionPreference.Full)

    @Test
    fun dividerStaysAtTheAnswerEdgeWithReducedMotion() =
        verify(density = 2, motion = HbMotionPreference.Reduced)

    private fun verify(density: Int, motion: HbMotionPreference) = runDesktopComposeUiTest(860, 980) {
        val historyOpen = mutableStateOf(false)
        val toolOpen = mutableStateOf(false)
        val reply = archivedReply()
        val stageKey = "reply/archive"
        val toolKey = "$stageKey/command"
        val answerBackground = Color(0xFFEECCAA)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(density.toFloat())) {
                HbTheme(appearance = HbAppearance.Light, motion = motion) {
                    Box(Modifier.fillMaxSize().background(Color.White).testTag("reply scene")) {
                        val focus = remember { AuroraWorkAccess(startedLive = false) }
                        AuroraReplyLayout(
                            history = {
                                AuroraReplyWork(
                                    reply = reply, expanded = historyOpen.value, touch = false, onToggle = {},
                                    focus = focus, reflow = null, finalResize = false, onResizeEnd = {},
                                ) { fading ->
                                    AuroraWorkTimeline(
                                        reply = reply,
                                        expandedSteps = setOf(stageKey),
                                        expandedEvents = if (toolOpen.value) setOf(toolKey) else emptySet(),
                                        touch = false,
                                        onAction = {},
                                        stageAnimations = focus.stageAnimations,
                                        fadingPromotedWork = fading,
                                    )
                                }
                            },
                            answer = {
                                Box(
                                    Modifier.fillMaxWidth().height(36.dp).background(answerBackground)
                                        .testTag("final answer"),
                                ) {
                                    BasicText("Final answer")
                                }
                            },
                            modifier = Modifier.width(396.dp),
                            historyHeight = focus.historyHeight,
                        )
                    }
                }
            }
        }

        val scene = onNodeWithTag("reply scene")
        val answer = onNodeWithTag("final answer")
        val dividerColor = HbAuroraColors.MessageDivider.toArgb()
        fun assertDivider(frame: String): Int {
            val bounds = answer.fetchSemanticsNode().boundsInRoot
            val answerTop = bounds.top.toInt()
            val pixels = scene.captureToImage().toPixelMap()
            val scan = 32 until bounds.right.toInt() - 32
            val painted = (0 until answerTop + 8).filter { y ->
                scan.all { x -> pixels[x, y].toArgb() == dividerColor }
            }
            assertEquals((answerTop - density until answerTop).toList(), painted, frame)
            assertTrue(
                scan.all { pixels[it, answerTop + 26 * density].toArgb() == answerBackground.toArgb() },
                "The answer stays painted during $frame",
            )
            return answerTop
        }

        fun frames(phase: String, count: Int): List<Int> = List(count) { index ->
            mainClock.advanceTimeByFrame()
            assertDivider("$phase frame ${index + 1}")
        }

        val collapsed = assertDivider("collapsed history")
        mainClock.autoAdvance = false
        try {
            runOnIdle { historyOpen.value = true }
            val openingHistoryAlone = frames("opening history alone", 27)
            runOnIdle { historyOpen.value = false }
            assertEquals(collapsed, frames("closing history alone", 35).last())

            runOnIdle { historyOpen.value = true }
            val openingHistory = frames("starting history", 6)
            runOnIdle { toolOpen.value = true }
            val openingTogether = frames("opening tool during history expansion", 24)
            assertTrue(openingTogether.last() - openingHistoryAlone.last() > 60, "The tool needs a visible expansion")

            runOnIdle { toolOpen.value = false }
            val closingToolAlone = frames("closing tool alone", 27)
            runOnIdle { toolOpen.value = true }
            assertEquals(openingTogether.last(), frames("reopening tool alone", 27).last())

            runOnIdle { toolOpen.value = false }
            val closingTool = frames("starting tool collapse", 4)
            runOnIdle { historyOpen.value = false }
            val closingTogether = frames("closing history during tool collapse", 35)
            assertEquals(collapsed, closingTogether.last())

            if (motion == HbMotionPreference.Full) {
                // Each new animation starts at the height its single-animation control would have shown.
                assertEquals(openingHistoryAlone.take(6), openingHistory)
                assertEquals(openingHistoryAlone[6], openingTogether.first())
                assertEquals(closingToolAlone.take(4), closingTool)
                assertEquals(closingToolAlone[4], closingTogether.first())
                assertTrue((openingHistory + openingTogether).zipWithNext().all { (a, b) -> a <= b })
                assertTrue((closingTool + closingTogether).zipWithNext().all { (a, b) -> a >= b })
                val moving = closingTogether.dropWhile { it == closingTogether.first() }
                    .takeWhile { it > collapsed + 10 * density }
                assertTrue(moving.size > 4, "History must visibly change over several frames")
                assertTrue(moving.windowed(4).none { it.distinct().size == 1 }, "History paused mid-collapse")
            }
        } finally {
            mainClock.autoAdvance = true
        }
    }

    private fun archivedReply(): Reply {
        val tool = WorkEvent(
            "command", "Run fixture command", "Read-only fixture",
            (1..12).joinToString("\n") { "Console row $it" },
            WorkEventKind.Check, StepStatus.Done, operation = ToolOperation.EXECUTE, command = "printf fixture",
        )
        val step = Step("archive", "Previous work", "", StepStatus.Done, listOf(tool))
        return Reply("reply", "12:00", text = "Final result", status = ReplyStatus.Completed, steps = listOf(step))
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.math.roundToInt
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

    @Test
    fun innerStageKeepsEightDpBeforeDividerThroughDisclosure() = verifyStageGap(HbMotionPreference.Full)

    @Test
    fun innerStageKeepsEightDpBeforeDividerWithReducedMotion() = verifyStageGap(HbMotionPreference.Reduced)

    private fun verifyStageGap(motion: HbMotionPreference) = runDesktopComposeUiTest(860, 980) {
        val density = 2
        val gap = 8 * density
        val stageOpen = mutableStateOf(true)
        val reply = archivedReply(includeThinking = true)
        setContent {
            ReplyFixture(reply, density, motion, historyOpen = true, stageOpen = stageOpen.value, toolOpen = false) {
                if (it is AiStudioAction.ToggleStep) stageOpen.value = !stageOpen.value
            }
        }

        val summary = onNodeWithText(ThinkingSummary, useUnmergedTree = true)
        val header = onNode(hasText(StageTitle) and hasClickAction())
        val openContentBottom = summary.fetchSemanticsNode().boundsInRoot.bottom.roundToInt()
        val openDivider = assertDivider("expanded stage", density, emptyBefore = gap) - density
        assertEquals(gap, openDivider - openContentBottom, "Gap after the last thinking summary line")

        mainClock.autoAdvance = false
        try {
            header.performClick()
            val closing = List(22) { frame ->
                mainClock.advanceTimeByFrame()
                assertDivider("stage closing frame $frame", density, emptyBefore = gap) - density
            }
            summary.assertDoesNotExist()
            val closedContentBottom = header.fetchSemanticsNode().boundsInRoot.bottom.roundToInt()
            assertEquals(gap, closing.last() - closedContentBottom, "Gap after the collapsed stage header")
            assertTrue((listOf(openDivider) + closing).zipWithNext().all { (a, b) -> a >= b })

            header.performClick()
            val opening = List(22) { frame ->
                mainClock.advanceTimeByFrame()
                assertDivider("stage opening frame $frame", density, emptyBefore = gap) - density
            }
            val reopenedContentBottom = summary.fetchSemanticsNode().boundsInRoot.bottom.roundToInt()
            assertEquals(gap, opening.last() - reopenedContentBottom, "Gap after reopening the stage")
            assertEquals(openDivider, opening.last())
            assertTrue((listOf(closing.last()) + opening).zipWithNext().all { (a, b) -> a <= b })

            if (motion == HbMotionPreference.Full) {
                assertTrue(closing.distinct().size > 3)
                assertTrue(opening.distinct().size > 3)
            }
        } finally {
            mainClock.autoAdvance = true
        }
    }

    private fun verify(density: Int, motion: HbMotionPreference) = runDesktopComposeUiTest(860, 980) {
        val historyOpen = mutableStateOf(false)
        val toolOpen = mutableStateOf(false)
        val reply = archivedReply()
        setContent {
            ReplyFixture(reply, density, motion, historyOpen.value, stageOpen = true, toolOpen = toolOpen.value)
        }

        fun frames(phase: String, count: Int): List<Int> = List(count) { index ->
            mainClock.advanceTimeByFrame()
            assertDivider("$phase frame ${index + 1}", density)
        }

        val collapsed = assertDivider("collapsed history", density)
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

    private fun ComposeUiTest.assertDivider(frame: String, density: Int, emptyBefore: Int = 0): Int {
        val bounds = onNodeWithTag(AnswerTag).fetchSemanticsNode().boundsInRoot
        val answerTop = bounds.top.roundToInt()
        val dividerTop = answerTop - density
        val pixels = onNodeWithTag(SceneTag).captureToImage().toPixelMap()
        val scan = 32 until bounds.right.roundToInt() - 32
        val dividerColor = HbAuroraColors.MessageDivider.toArgb()
        val painted = (0 until answerTop + 8).filter { y ->
            scan.all { x -> pixels[x, y].toArgb() == dividerColor }
        }
        assertEquals((dividerTop until answerTop).toList(), painted, frame)
        val background = Color.White.toArgb()
        for (y in dividerTop - emptyBefore until dividerTop) {
            assertTrue(
                scan.all { x -> pixels[x, y].toArgb() == background },
                "Work spills into the gap at y=$y in $frame",
            )
        }
        assertTrue(
            scan.all { pixels[it, answerTop + 26 * density].toArgb() == AnswerBackground.toArgb() },
            "The answer stays painted during $frame",
        )
        return answerTop
    }

    @Composable
    private fun ReplyFixture(
        reply: Reply,
        density: Int,
        motion: HbMotionPreference,
        historyOpen: Boolean,
        stageOpen: Boolean,
        toolOpen: Boolean,
        onAction: (AiStudioAction) -> Unit = {},
    ) {
        val stageKey = "${reply.id}/${reply.steps.single().id}"
        CompositionLocalProvider(LocalDensity provides Density(density.toFloat())) {
            HbTheme(appearance = HbAppearance.Light, motion = motion, fontFamily = HbAuroraFont()) {
                Box(Modifier.fillMaxSize().background(Color.White).testTag(SceneTag)) {
                    val focus = remember { AuroraWorkAccess(startedLive = false) }
                    AuroraReplyLayout(
                        history = {
                            AuroraReplyWork(
                                reply = reply, expanded = historyOpen, touch = false, onToggle = {},
                                focus = focus, reflow = null, finalResize = false, onResizeEnd = {},
                            ) { fading ->
                                AuroraWorkTimeline(
                                    reply = reply,
                                    expandedSteps = if (stageOpen) setOf(stageKey) else emptySet(),
                                    expandedEvents = if (toolOpen) setOf("$stageKey/command") else emptySet(),
                                    touch = false, onAction = onAction,
                                    stageAnimations = focus.stageAnimations, fadingPromotedWork = fading,
                                )
                            }
                        },
                        answer = {
                            Box(Modifier.fillMaxWidth().height(36.dp).background(AnswerBackground).testTag(AnswerTag)) {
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

    private fun archivedReply(includeThinking: Boolean = false): Reply {
        val tool = WorkEvent(
            "command", "Run fixture command", "Read-only fixture",
            (1..12).joinToString("\n") { "Console row $it" },
            WorkEventKind.Check, StepStatus.Done, operation = ToolOperation.EXECUTE, command = "printf fixture",
        )
        val events = if (includeThinking) {
            listOf(
                tool,
                WorkEvent(
                    "thinking", "Размышления", ThinkingSummary, "Сверяю отчёт.",
                    WorkEventKind.Thinking, StepStatus.Done,
                ),
            )
        } else listOf(tool)
        val step = Step("archive", StageTitle, "", StepStatus.Done, events)
        return Reply("reply", "12:00", text = "Final result", status = ReplyStatus.Completed, steps = listOf(step))
    }

    private companion object {
        const val SceneTag = "reply scene"
        const val AnswerTag = "final answer"
        const val StageTitle = "Previous work"
        const val ThinkingSummary = "Проверяю отчёт.\nЗаканчиваю сверку."
        val AnswerBackground = Color(0xFFEECCAA)
    }
}

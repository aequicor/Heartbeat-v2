package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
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
internal class AuroraStageHandoffTest {

    @Test
    fun visibleResultAndExpandedOutputSurviveTheHandoffToTheNextStage() = verifyHandoff(grouped = true)

    @Test
    fun singleExpandedToolHandsOffWithoutTheTimelineBottomRebounding() = verifyHandoff(grouped = false)

    @Test
    fun twoExpandedToolsHandOffWhenTheResultAndNextStageArriveTogether() =
        verifyHandoff(grouped = true, resultLeadFrames = 0)

    @Test
    fun twoExpandedToolsHandOffWhenTheNextStageArrivesOneFrameAfterTheResult() =
        verifyHandoff(grouped = true, resultLeadFrames = 1)

    private fun verifyHandoff(grouped: Boolean, resultLeadFrames: Int = 24) = runDesktopComposeUiTest(860, 920) {
        val immediateHandoff = resultLeadFrames <= 1
        val first = Step(
            "first", PreviousTitle, "", StepStatus.Current,
            events = buildList {
                if (immediateHandoff) {
                    add(console("other", "echo fixture", SecondOutput))
                } else if (grouped) {
                    add(WorkEvent("search", "Search fixtures", "Search complete", "",
                        WorkEventKind.Search, StepStatus.Done))
                }
                val lines = if (immediateHandoff) 3 else 9
                add(console("console", "printf fixture", (1..lines).joinToString("\n") { "Console line $it" }))
            },
        )
        val reply = mutableStateOf(Reply("reply", "12:00", steps = listOf(first)))
        val expandedEvents = mutableStateOf(buildSet {
            add("reply/first/console")
            if (immediateHandoff) add("reply/first/other")
        })
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(
                    appearance = HbAppearance.Light, motion = HbMotionPreference.Full, fontFamily = HbAuroraFont(),
                ) {
                    Box(Modifier.fillMaxSize().background(Color.White).testTag(Scene)) {
                        AuroraWorkTimeline(
                            reply.value, expandedSteps = emptySet(), expandedEvents = expandedEvents.value,
                            touch = false, onAction = {}, modifier = Modifier.width(400.dp).testTag(Timeline),
                        )
                    }
                }
            }
        }
        val scene = onNodeWithTag(Scene)
        val timeline = onNodeWithTag(Timeline)
        val title = onNodeWithText(PreviousTitle, useUnmergedTree = true)
        val result = onAllNodesWithText(Result, useUnmergedTree = true)
        val next = onAllNodesWithText(NextTitle, useUnmergedTree = true)
        val outputTexts = if (immediateHandoff) listOf("Console line 1", "Other output 1") else listOf("Console line 1")
        val outputs = outputTexts.map { onAllNodesWithText(it, substring = true, useUnmergedTree = true) }
        waitUntil(timeoutMillis = 5_000) { outputs.all { it.fetchSemanticsNodes().isNotEmpty() } }
        if (immediateHandoff) {
            val pixels = scene.captureToImage().toPixelMap()
            assertTrue(outputs.all { nodes -> nodes.fetchSemanticsNodes().any { pixels.inkIn(it.boundsInRoot) > 100 } })
        }
        fun sample(includeResult: Boolean, trackStageTitle: Boolean = true): Frame {
            val pixels = scene.captureToImage().toPixelMap()
            val panel = pixels.visibleConsole()
            val titleBounds = if (trackStageTitle) title.fetchSemanticsNode().boundsInRoot else Rect.Zero
            val resultBounds = if (includeResult) {
                result.fetchSemanticsNodes().singleOrNull()?.boundsInRoot ?: Rect.Zero
            } else Rect.Zero
            val nextBounds = next.fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.takeUnless { it.isEmpty }
            val nextInk = nextBounds?.let { pixels.inkIn(it) } ?: 0
            val axisStart = titleBounds.center.y.roundToInt()
            val resultBottom = resultBounds.bottom.roundToInt()
            val axisEnd = if (immediateHandoff) {
                val nextCenter = if (nextInk > 40) nextBounds?.center?.y?.roundToInt() ?: 0 else 0
                maxOf(panel.bottom.roundToInt(), resultBottom, nextCenter)
            } else resultBottom
            return Frame(
                timelineBottom = timeline.fetchSemanticsNode().boundsInRoot.bottom.roundToInt(),
                panelHeight = panel.height.roundToInt(),
                panelInk = pixels.inkIn(panel),
                titleBaseline = if (trackStageTitle) titleBounds.top.roundToInt() + title.textBaseline() else 0,
                titleInk = pixels.inkIn(titleBounds),
                resultTop = resultBounds.top.roundToInt(),
                resultBottom = resultBottom,
                resultInk = pixels.inkIn(resultBounds),
                nextTop = nextBounds?.top?.roundToInt(),
                nextInk = nextInk,
                longestAxisGap = if (includeResult && trackStageTitle) {
                    pixels.longestAxisGap(axisStart, axisEnd, exactWhite = immediateHandoff)
                } else 0,
            )
        }

        val beforeResult = sample(includeResult = false)
        assertTrue(beforeResult.panelHeight > 120, "An expanded output panel must be visible")
        assertTrue(beforeResult.panelInk > 100, "The expanded console must contain visible output")
        val withResult = first.copy(result = Result)

        mainClock.autoAdvance = false
        try {
            if (resultLeadFrames > 0) runOnIdle { reply.value = reply.value.copy(steps = listOf(withResult)) }
            repeat(resultLeadFrames) { index ->
                mainClock.advanceTimeByFrame()
                val frame = sample(includeResult = false)
                assertEquals(beforeResult.panelHeight, frame.panelHeight, "Active panel changed on frame $index")
                assertTrue(frame.panelInk >= beforeResult.panelInk * .9f, "Output vanished on frame $index")
                assertEquals(beforeResult.titleBaseline, frame.titleBaseline)
            }
            val beforeNextStage = sample(includeResult = true)
            if (!immediateHandoff) assertTrue(beforeNextStage.resultInk > 40)

            runOnIdle {
                if (!grouped || immediateHandoff) expandedEvents.value = emptySet()
                reply.value = reply.value.copy(steps = listOf(
                    withResult.copy(status = StepStatus.Done),
                    Step(
                        "next", NextTitle, "", StepStatus.Current,
                        events = listOf(
                            WorkEvent("inspect", "Inspect result", "", "", WorkEventKind.Search, StepStatus.Current),
                        ),
                    ),
                ))
            }
            val frames = List(30) {
                mainClock.advanceTimeByFrame()
                sample(includeResult = true, trackStageTitle = grouped)
            }
            assertEquals(beforeNextStage.panelHeight, frames.first().panelHeight, "The outgoing panel snapped closed")
            assertTrue(frames.first().panelInk >= beforeNextStage.panelInk * .9f, "Console output vanished on handoff")
            assertEquals(0, frames.last().panelHeight)
            if (grouped) assertTrue(frames.all { it.titleInk > 40 }, "Outgoing title disappeared: $frames")
            val resultFrames = if (immediateHandoff) {
                (listOf(beforeNextStage) + frames).dropWhile { it.resultInk == 0 }
            } else frames
            assertTrue(resultFrames.isNotEmpty(), "The intermediate result never appeared")
            val minimumInk = if (immediateHandoff) 0 else 40
            assertTrue(resultFrames.all { it.resultInk > minimumInk }, "Visible result disappeared: $frames")
            val axisAllowance = if (immediateHandoff) 2 else 20
            assertTrue(frames.all { it.longestAxisGap <= axisAllowance }, "The axis broke near the result: $frames")
            assertTrue(
                frames.all { frame ->
                    val followsResult = frame.nextTop?.let { it >= frame.resultBottom } == true
                    frame.nextInk <= 40 || frame.resultInk > 40 && followsResult
                },
                "Incoming title appeared before the result or overlapped it: $frames",
            )
            val rises = resultFrames.zipWithNext { a, b -> a.resultTop - b.resultTop }
            assertTrue(
                rises.all { it >= -1 }, "The result reversed: $frames",
            )
            val largestRise = rises.maxOrNull() ?: 0
            assertTrue(
                largestRise < beforeNextStage.panelHeight / 5, "The result rose $largestRise px in one frame: $frames",
            )
            if (!immediateHandoff) assertEquals(beforeNextStage.resultTop, frames.first().resultTop)
            if (grouped) {
                assertEquals(beforeNextStage.titleBaseline, frames.first().titleBaseline)
            }
            if (!grouped || immediateHandoff) {
                val bottoms = listOf(beforeNextStage.timelineBottom) + frames.map { it.timelineBottom }
                assertTrue(bottoms.last() < bottoms.first(), "The outgoing tool never freed space: $bottoms")
                assertTrue(
                    bottoms.zipWithNext().all { (before, after) -> after <= before + 1 },
                    "The timeline bottom rebounded during handoff: $bottoms",
                )
            }
            assertTrue(frames.last().resultTop < resultFrames.first().resultTop - 120)
            assertTrue(frames.last().nextInk > 40, "The next stage must be visible after the handoff")
        } finally {
            mainClock.autoAdvance = true
        }
    }

    private fun console(id: String, command: String, output: String) = WorkEvent(
        id, command, "Command complete", output, WorkEventKind.Check, StepStatus.Done,
        operation = ToolOperation.EXECUTE, command = command,
    )

    private fun PixelMap.visibleConsole(): Rect {
        val color = HbAuroraColors.WorkAccess
        val probeX = 700
        // The outgoing panel can be blended with white as it closes.
        val rows = (0 until height).filter { y ->
            val pixel = this[probeX, y]
            pixel != Color.White && pixel.red >= color.red && pixel.green >= color.green && pixel.blue >= color.blue
        }
        return if (rows.isEmpty()) Rect.Zero else Rect(80f, rows.first().toFloat(), 660f, rows.last() + 1f)
    }

    private fun PixelMap.longestAxisGap(start: Int, end: Int, exactWhite: Boolean): Int {
        val colors = setOf(
            HbAuroraColors.StageLine.toArgb(), HbAuroraColors.StageComplete.toArgb(),
            HbAuroraColors.Primary.toArgb(), HbAuroraColors.Green.toArgb(), HbAuroraColors.WorkRunning.toArgb(),
        )
        val x = 34
        val connected = (start until end).filter { y ->
            (x - 1..x).any { col ->
                val pixel = this[col, y]
                if (exactWhite) pixel != Color.White else pixel.toArgb() in colors
            }
        }
        return (listOf(start - 1) + connected + end).zipWithNext { a, b -> b - a - 1 }.max()
    }

    private fun PixelMap.inkIn(bounds: Rect): Int {
        if (bounds.isEmpty) return 0
        val x = bounds.left.roundToInt() until bounds.right.roundToInt()
        val y = bounds.top.roundToInt() until bounds.bottom.roundToInt()
        return y.sumOf { row -> x.count { column -> this[column, row].red < .7f && this[column, row].green < .7f } }
    }

    private fun SemanticsNodeInteraction.textBaseline(): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single().firstBaseline.roundToInt()
    }

    private data class Frame(
        val timelineBottom: Int,
        val panelHeight: Int,
        val panelInk: Int,
        val titleBaseline: Int,
        val titleInk: Int,
        val resultTop: Int,
        val resultBottom: Int,
        val resultInk: Int,
        val nextTop: Int?,
        val nextInk: Int,
        val longestAxisGap: Int,
    )

    private companion object {
        const val Scene = "stage handoff scene"
        const val Timeline = "stage handoff timeline"
        const val PreviousTitle = "Checking the inventory"
        const val NextTitle = "Verifying the result"
        const val Result = "The inventory is checked."
        val SecondOutput = (1..3).joinToString("\n") { "Other output $it" }
    }
}

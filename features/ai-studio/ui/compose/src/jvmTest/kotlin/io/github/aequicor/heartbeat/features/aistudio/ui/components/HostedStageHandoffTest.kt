package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.Image
import ru.aequicor.uikit.theme.Aurora

/** The handoff is exercised through the production adapter and actual kit transcript. */
@OptIn(ExperimentalTestApi::class)
internal class HostedStageHandoffTest {
    @Test
    fun visibleResultAndOutputRemainVisibleDuringHandoff() = verifyHandoff(24)

    @Test
    fun resultAndNextStepMayArriveTogether() = verifyHandoff(0)

    @Test
    fun resultMayLeadTheNextStepByOneFrame() = verifyHandoff(1)

    private class Fixture {
        val event = Screen.WorkEvent("console", "printf fixture", "Command complete",
            (1..9).joinToString("\n") { "Console line $it" }, Screen.WorkEventKind.Check,
            Screen.StepStatus.Done, operation = Screen.ToolOperation.EXECUTE, command = "printf fixture")
        val search = Screen.WorkEvent("search", "Search fixtures", "Search complete", "Search result",
            Screen.WorkEventKind.Search, Screen.StepStatus.Done)
        val first = Screen.Step("first", FirstTitle, "", Screen.StepStatus.Current, listOf(search, event))
        val chat = Screen.Chat("fixture", "Fixture", "")
        val initial = Screen.Reply("reply", "12:00", steps = listOf(first))
        val state = mutableStateOf(Screen(loading = false, chat = chat,
            messages = listOf(Screen.User("prompt", "11:59", "Check the inventory")), live = initial,
            activity = Screen.Activity.Running, expandedEvents = setOf("reply/first/console")))
        val draft = MutableStateFlow(Screen.Draft(chat.id))
        val live = MutableStateFlow(Screen.LiveText())
        var axisColors = setOf<Int>()
        var timeline = Color.Unspecified
        var markerColors = listOf<Color>()
        var panelColor = 0
    }

    private data class Probe(val output: Rect, val panel: Rect, val x: Int, val ink: Int, val rows: Int)

    private fun ComposeUiTest.install(fixture: Fixture) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full,
                    fontFamily = HbAuroraFont()) {
                    fixture.panelColor = Aurora.colors.chatWorkSurface.toArgb()
                    fixture.timeline = Aurora.colors.chatTimeline
                    fixture.markerColors = listOf(Aurora.colors.chatStep, Aurora.colors.chatToolMarker,
                        Aurora.colors.primary, Aurora.colors.danger)
                    fixture.axisColors = setOf(Aurora.colors.chatTimeline.toArgb(), Aurora.colors.chatStep.toArgb(),
                        Aurora.colors.chatToolMarker.toArgb(), Aurora.colors.primary.toArgb(),
                        Aurora.colors.danger.toArgb())
                    AuroraWorkspace(fixture.state.value, fixture.draft, fixture.live, backdrop = null,
                        touch = false, onAction = {},
                        showNavigation = false, modifier = Modifier.fillMaxSize().background(Color.White)
                            .testTag(Scene))
                }
            }
        }
    }

    private fun verifyHandoff(leadFrames: Int) = runDesktopComposeUiTest(1440, 1800) {
        val fixture = Fixture()
        install(fixture)
        val state = fixture.state
        val initial = fixture.initial
        val first = fixture.first
        val scene = onNodeWithTag(Scene)
        val output = onAllNodesWithText("Console line 1", substring = true, useUnmergedTree = true)
        val result = onAllNodesWithText(Result, useUnmergedTree = true)
        waitUntil(timeoutMillis = 5_000) { output.fetchSemanticsNodes().isNotEmpty() }
        val probe = measureInitial(fixture, output.fetchSemanticsNodes().first().boundsInRoot, leadFrames)
        mainClock.autoAdvance = false
        try {
            if (leadFrames > 0) runOnIdle { state.value = state.value.copy(live = initial.copy(steps =
                listOf(first.copy(result = Result)))) }
            repeat(leadFrames) {
                mainClock.advanceTimeByFrame()
                assertTrue(scene.captureToImage().toPixelMap().inkIn(probe.output) >= probe.ink * .9f,
                    "Expanded output disappeared before the next stage")
            }
            if (leadFrames > 1) assertTrue(result.fetchSemanticsNodes().isNotEmpty(),
                "Result must be visible before handoff")
            runOnIdle {
                val finished = first.copy(status = Screen.StepStatus.Done, result = Result)
                val following = Screen.Step("next", NextTitle, "", Screen.StepStatus.Current, listOf(
                    Screen.WorkEvent("inspect", "Inspect result", "", "", Screen.WorkEventKind.Search,
                        Screen.StepStatus.Current),
                ))
                state.value = state.value.copy(live = initial.copy(steps = listOf(finished, following)))
            }
            val frames = List(30) { index ->
                mainClock.advanceTimeByFrame()
                captureFrame(fixture, probe, leadFrames, index)
            }
            assertContinuity(frames, probe, leadFrames)
            assertTrue(output.fetchSemanticsNodes().isEmpty(), "The previous output must finish closing")
        } finally {
            mainClock.autoAdvance = true
        }
    }

    private fun ComposeUiTest.measureInitial(fixture: Fixture, bounds: Rect, leadFrames: Int): Probe {
        val outputBounds = bounds
        val panelBounds = onNodeWithTag("tool-output-console", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        // The test tag precedes the panel's trailing inset. Probe inside the
        // painted surface, away from its text and borders.
        val panelProbeX = panelBounds.center.x.roundToInt()
        val beforeImage = onNodeWithTag(Scene).captureToImage()
        val beforePixels = beforeImage.toPixelMap()
        val before = beforePixels.inkIn(outputBounds)
        val panelRange = panelBounds.top.roundToInt().coerceAtLeast(0) until
            panelBounds.bottom.roundToInt().coerceAtMost(beforePixels.height)
        val beforePanel = panelRange.count { y -> beforePixels[panelProbeX, y].toArgb() == fixture.panelColor }
        assertTrue(before > 100, "Expanded output must be painted before the handoff")
        if (beforePanel <= 100) {
            val directory = File("build/reports/aurora/handoff").apply { mkdirs() }
            Image.makeFromBitmap(beforeImage.asSkiaBitmap()).use { bitmap ->
                bitmap.encodeToData()!!.use { data -> File(directory, "lead-$leadFrames-before.png")
                    .writeBytes(data.bytes) }
            }
        }
        assertTrue(beforePanel > 100,
            "Expanded output panel must be painted before the handoff " +
                "(rows=$beforePanel, bounds=$panelBounds, probe=$panelProbeX, color=${fixture.panelColor})",
        )
        return Probe(outputBounds, panelBounds, panelProbeX, before, beforePanel)
    }

    private fun ComposeUiTest.captureFrame(fixture: Fixture, probe: Probe, leadFrames: Int, index: Int): Frame {
        val image = onNodeWithTag(Scene).captureToImage()
        val pixels = image.toPixelMap()
        val stepBounds = onNodeWithTag("step-first", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val resultBounds = onAllNodesWithText(Result, useUnmergedTree = true).fetchSemanticsNodes()
            .singleOrNull()?.boundsInRoot
        val nextBounds = onAllNodesWithText(NextTitle, useUnmergedTree = true).fetchSemanticsNodes()
            .firstOrNull()?.boundsInRoot
        val gap = axisGap(pixels, stepBounds, resultBounds, fixture)
        val frame = Frame(resultBounds?.top?.roundToInt(), resultBounds?.bottom?.roundToInt(),
            resultBounds?.let { pixels.inkIn(it) } ?: 0, nextBounds?.top?.roundToInt(),
            nextBounds?.let { pixels.inkIn(it) } ?: 0, pixels.inkIn(probe.output), gap,
            (probe.panel.top.roundToInt().coerceAtLeast(0) until probe.panel.bottom.roundToInt()
                .coerceAtMost(pixels.height))
                .count { y -> pixels[probe.x, y].toArgb() == fixture.panelColor })
        val tolerance = if (leadFrames <= 1) 2 else AxisAllowance
        if (gap > tolerance || frame.resultTop != null && frame.resultInk == 0) {
            val directory = File("build/reports/aurora/handoff").apply { mkdirs() }
            Image.makeFromBitmap(image.asSkiaBitmap()).use { bitmap ->
                bitmap.encodeToData()!!.use { data -> File(directory, "lead-$leadFrames-frame-$index.png")
                    .writeBytes(data.bytes) }
            }
        }
        return frame
    }

    private fun axisGap(pixels: PixelMap, stepBounds: Rect, resultBounds: Rect?, fixture: Fixture): Int {
        val axisX = (stepBounds.left + 10f).roundToInt()
        val start = stepBounds.center.y.roundToInt()
        val end = resultBounds?.bottom?.roundToInt() ?: start
        val connected = (start until end).filter { y ->
            (axisX - 1..axisX).any { x ->
                val pixel = pixels[x, y]
                // The fading hollow marker composites white over the rail. Require the
                // actual timeline hue on its two center pixels, not just any nonwhite ink.
                pixel.toArgb() in fixture.axisColors || pixel.isMarkerInk(fixture.timeline)
            } ||
                // A hollow marker overlays the line with antialiased ink. Its
                // ring is accepted only when an actual nearby marker pixel
                // matches a token composited over the white message surface.
                (axisX - 9..axisX + 9).any { x ->
                    fixture.markerColors.any { color -> pixels[x, y].isMarkerInk(color) }
                }
        }
        return (listOf(start - 1) + connected + end).zipWithNext { a, b -> b - a - 1 }.max()
    }

    private fun assertContinuity(frames: List<Frame>, probe: Probe, leadFrames: Int) {
        assertTrue(frames.first().outputInk >= probe.ink * .9f, "Output vanished on the first handoff frame: $frames")
        assertTrue(frames.first().panelRows >= probe.rows * .9f,
            "Output panel vanished on the first handoff frame: $frames")
        val minimumInk = if (leadFrames <= 1) 0 else 40
        val results = frames.dropWhile { it.resultTop == null || it.resultInk <= minimumInk }
        assertTrue(results.isNotEmpty(), "The intermediate result never appeared: $frames")
        assertTrue(results.all { it.resultInk > minimumInk }, "The visible result flickered: $frames")
        val axisAllowance = if (leadFrames <= 1) 2 else AxisAllowance
        assertTrue(results.all { it.axisGap <= axisAllowance }, "The work axis broke: $frames")
        assertTrue(frames.all { frame ->
            frame.nextInk <= 40 || frame.resultInk > 40 && frame.resultBottom != null &&
                frame.nextTop != null && frame.nextTop >= frame.resultBottom
        }, "The next stage overlapped or preceded the result: $frames")
        val rises = results.zipWithNext { a, b -> requireNotNull(a.resultTop) - requireNotNull(b.resultTop) }
        assertTrue(rises.all { it >= -1 }, "The result reversed during handoff: $frames")
        assertTrue(rises.all { it < probe.output.height / 5 }, "The result jumped during handoff: $frames")
        assertTrue(frames.last().nextInk > 40, "The next stage must be visible: $frames")
        assertTrue(frames.last().panelRows == 0, "The outgoing panel is still painted: $frames")
    }

    private fun Color.isMarkerInk(marker: Color): Boolean {
        val redContrast = 1f - marker.red
        if (redContrast <= 0f) return false
        val alpha = (1f - red) / redContrast
        val greenExpected = 1f - alpha * (1f - marker.green)
        val blueExpected = 1f - alpha * (1f - marker.blue)
        return alpha in .35f..1.02f && kotlin.math.abs(green - greenExpected) <= .02f && kotlin.math
            .abs(blue - blueExpected) <= .02f
    }

    private fun androidx.compose.ui.graphics.PixelMap.inkIn(bounds: Rect): Int {
        val left = bounds.left.roundToInt().coerceIn(0, width)
        val right = bounds.right.roundToInt().coerceIn(left, width)
        val top = bounds.top.roundToInt().coerceIn(0, height)
        val bottom = bounds.bottom.roundToInt().coerceIn(top, height)
        return (top until bottom).sumOf { y ->
            (left until right).count { x -> this[x, y].red < .7f && this[x, y].green < .7f }
        }
    }

    private data class Frame(val resultTop: Int?, val resultBottom: Int?, val resultInk: Int,
        val nextTop: Int?, val nextInk: Int, val outputInk: Int, val axisGap: Int, val panelRows: Int)

    private companion object {
        const val Scene = "hosted-handoff-scene"
        const val FirstTitle = "Checking the inventory"
        const val Result = "The inventory is checked."
        const val NextTitle = "Verifying the result"
        const val AxisAllowance = 20
    }
}

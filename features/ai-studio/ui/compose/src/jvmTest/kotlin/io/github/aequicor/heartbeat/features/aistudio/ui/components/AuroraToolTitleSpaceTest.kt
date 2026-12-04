package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraToolTitleSpaceTest {

    @Test
    fun titleReclaimsTheSpaceDuringHoverStatusUpdatesAndDisclosure() = verify(HbMotionPreference.Full)

    @Test
    fun reducedMotionChangesTitleSpaceOnHoverAndKeyboardFocus() = verify(HbMotionPreference.Reduced)

    @Test
    fun completedDiffKeepsItsCounterWhenTheHoverControlsAreHidden() = runDesktopComposeUiTest(1000, 760) {
        val status = mutableStateOf(StepStatus.Current)
        val counter = "+120 −37"
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Reduced) {
                    Box(Modifier.fillMaxSize().testTag(sceneTag)) {
                        Box(Modifier.width(400.dp), propagateMinConstraints = true) {
                            AuroraAgentMessage(
                                reply(status.value, title, counter), expanded = false,
                                expandedSteps = setOf("reply/phase"), expandedEvents = emptySet(),
                                touch = false, onAction = {}, modifier = Modifier.testTag(bubbleTag),
                            )
                        }
                    }
                }
            }
        }
        val titleText = onNode(hasText(title) and hasAnyAncestor(hasTestTag(bubbleTag)), useUnmergedTree = true)
        val row = onNode(hasText(title) and hasClickAction())
        val scene = onNodeWithTag(sceneTag)
        val count = onNodeWithText(counter)
        val bubble = onNodeWithTag(bubbleTag)
        fun leave() = scene.performMouseInput { moveTo(Offset(950f, 650f), delayMillis = 0) }
        fun assertPaintedCount() {
            count.assertExists()
            val pixels = onNodeWithText(counter, useUnmergedTree = true).inkPixels()
            assertTrue(pixels.any { pixel -> (pixel ushr 16 and 0xFF) < 150 }, "The diff counter should be painted")
        }
        leave()
        count.assertDoesNotExist()
        val current = titleText.measureTitle()
        val stableBubble = bubble.bounds()

        runOnIdle { status.value = StepStatus.Done }
        assertPaintedCount()
        val complete = titleText.measureTitle()
        assertTrue(complete.width < current.width, "The visible diff counter should shorten the resting title")
        assertTrue(complete.visibleEnd < current.visibleEnd)
        assertEquals(stableBubble, bubble.bounds())

        row.performMouseInput { moveTo(center, delayMillis = 0) }
        val hovered = titleText.measureTitle()
        assertTrue(hovered.width < complete.width)
        assertPaintedCount()
        onNodeWithText(StepStatus.Done.label).assertExists()
        leave()
        assertEquals(complete, titleText.measureTitle())
        assertPaintedCount()
        onNodeWithText(StepStatus.Done.label).assertDoesNotExist()
        assertEquals(stableBubble, bubble.bounds())
    }

    private fun verify(motion: HbMotionPreference) = runDesktopComposeUiTest(1000, 760) {
        val expanded = mutableStateOf(true)
        val status = mutableStateOf(StepStatus.Current)
        val displayedTitle = mutableStateOf(title)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = motion) {
                    HbDesktopFocusIndication(Modifier.fillMaxSize().testTag(sceneTag)) {
                        Column {
                            BasicText(focusAnchor, Modifier.focusable())
                            Box(Modifier.width(400.dp), propagateMinConstraints = true) {
                                val opened = setOf("reply/phase/neighbor") +
                                    if (expanded.value) setOf("reply/phase/tool") else emptySet()
                                AuroraAgentMessage(
                                    reply(status.value, displayedTitle.value), expanded = false,
                                    expandedSteps = setOf("reply/phase"),
                                    expandedEvents = opened, touch = false,
                                    onAction = { action ->
                                        if (action is AiStudioAction.ToggleWorkEvent) expanded.value = !expanded.value
                                    },
                                    modifier = Modifier.testTag(bubbleTag),
                                )
                            }
                        }
                    }
                }
            }
        }

        val scene = onNodeWithTag(sceneTag)
        val bubble = onNodeWithTag(bubbleTag)
        val row = onNode(hasText(title) and hasClickAction())
        val titleText = onNode(hasText(title) and hasAnyAncestor(hasTestTag(bubbleTag)), useUnmergedTree = true)
        val neighborBody = onNodeWithText(neighborOutput, useUnmergedTree = true)
        val targetBody = onNodeWithText(targetOutput, useUnmergedTree = true)
        val copyButtons = onAllNodes(hasContentDescription("Копировать вывод"))
        val neighborCopy = copyButtons[0]
        val targetCopy = copyButtons[1]
        val anchor = onNodeWithText(focusAnchor)
        fun enter() = row.performMouseInput { moveTo(Offset(12f, center.y), delayMillis = 0) }
        fun leave() = scene.performMouseInput { moveTo(Offset(8f, 8f), delayMillis = 0) }
        fun updateFrame() = mainClock.advanceTimeByFrame()
        fun waitForHoverMotion() = mainClock.advanceTimeBy(384)

        leave()
        waitForIdle()
        copyButtons.assertCountEquals(2)
        val idle = titleText.measureTitle()
        val restingGap = row.bounds().right - idle.origin.x - idle.width
        val padding = with(Density(2f)) { HbAuroraLayout.Space.toPx() }
        assertTrue(restingGap in 0f..(padding + 2f), "Only the header padding should follow the resting title")
        val openBounds = listOf(bubble, row, neighborBody, neighborCopy, targetBody, targetCopy).map { it.bounds() }
        val neighborInk = neighborBody.inkPixels()
        val copyInk = neighborCopy.inkPixels()
        fun assertOpenGeometry() {
            val currentBounds = listOf(bubble, row, neighborBody, neighborCopy, targetBody, targetCopy)
                .map { it.bounds() }
            assertEquals(openBounds, currentBounds)
            assertEquals(idle.origin, titleText.bounds().topLeft)
        }
        fun sampleMotion(rasters: MutableList<StatusFrame>): List<TitleMeasure> = List(24) {
            updateFrame()
            assertOpenGeometry()
            val measure = titleText.measureTitle()
            if (motion == HbMotionPreference.Full) {
                rasters += StatusFrame(measure.origin.x + measure.width, row.captureToImage().toPixelMap())
            }
            measure
        }
        fun statusMask(status: StepStatus) = row.statusMask(onNodeWithText(status.label, useUnmergedTree = true))

        mainClock.autoAdvance = false
        enter()
        val enterRaster = mutableListOf<StatusFrame>()
        val entering = sampleMotion(enterRaster)
        val hovered = entering.last()
        assertTrue(hovered.width < idle.width, "The visible controls should take space from the title")
        assertTrue(hovered.visibleEnd < idle.visibleEnd, "The rendered title should show fewer characters")
        verifyMotion(motion, listOf(idle) + entering, shrinking = true)
        val reservedTitleRight = hovered.origin.x + hovered.width
        if (motion == HbMotionPreference.Full) {
            assertWholeStatus(statusMask(StepStatus.Current), enterRaster, reservedTitleRight)
        }

        for (next in listOf(StepStatus.Done, StepStatus.Failed)) {
            runOnIdle { status.value = next }
            updateFrame()
            onNodeWithText(next.label).assertExists()
            assertEquals(hovered, titleText.measureTitle())
            assertOpenGeometry()
        }
        assertContentEquals(neighborInk, neighborBody.inkPixels())
        assertContentEquals(copyInk, neighborCopy.inkPixels())

        val leavingMask = if (motion == HbMotionPreference.Full) statusMask(StepStatus.Failed) else null
        leave()
        val leaveRaster = mutableListOf<StatusFrame>()
        val leaving = sampleMotion(leaveRaster)
        assertEquals(idle, leaving.last())
        verifyMotion(motion, listOf(hovered) + leaving, shrinking = false)
        if (leavingMask != null) assertWholeStatus(leavingMask, leaveRaster, reservedTitleRight)

        for (inside in listOf(true, false, true, false)) {
            var previous = titleText.measureTitle()
            if (inside) enter() else leave()
            repeat(2) {
                updateFrame()
                assertOpenGeometry()
                val frame = titleText.measureTitle()
                assertTrue(frame.width in hovered.width..idle.width)
                assertTrue(frame.visibleEnd in hovered.visibleEnd..idle.visibleEnd)
                assertTrue(if (inside) frame.width <= previous.width else frame.width >= previous.width)
                previous = frame
            }
        }
        waitForHoverMotion()
        assertOpenGeometry()
        assertEquals(idle, titleText.measureTitle())

        enter()
        waitForHoverMotion()
        row.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        repeat(20) {
            updateFrame()
            val current = bubble.bounds()
            assertEquals(openBounds.first().topLeft, current.topLeft)
            assertEquals(openBounds.first().right, current.right)
            assertEquals(openBounds[2], neighborBody.bounds())
            assertEquals(openBounds[3], neighborCopy.bounds())
            assertEquals(hovered, titleText.measureTitle())
        }
        targetBody.assertDoesNotExist()
        copyButtons.assertCountEquals(1)
        assertTrue(bubble.bounds().height < openBounds.first().height)
        assertContentEquals(neighborInk, neighborBody.inkPixels())
        assertContentEquals(copyInk, neighborCopy.inkPixels())
        leave()
        waitForHoverMotion()
        assertEquals(idle, titleText.measureTitle())

        if (motion == HbMotionPreference.Reduced) {
            anchor.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
            anchor.performKeyInput { pressKey(Key.Tab) }
            row.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
            updateFrame()
            row.assertIsFocused()
            assertEquals(hovered, titleText.measureTitle())
            anchor.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
            updateFrame()
            assertEquals(idle, titleText.measureTitle())

            val borderline = title.take((idle.visibleEnd + hovered.visibleEnd) / 2).trimEnd()
            for ((sample, truncates) in listOf(borderline to true, "Read a row" to false)) {
                runOnIdle { displayedTitle.value = sample }
                updateFrame()
                val sampleText = onNode(
                    hasText(sample) and hasAnyAncestor(hasTestTag(bubbleTag)), useUnmergedTree = true,
                )
                val sampleRow = onNode(hasText(sample) and hasClickAction())
                assertTrue(!sampleText.titleLayout(sample).hasVisualOverflow, "The resting title should fit: $sample")
                sampleRow.performMouseInput { moveTo(center, delayMillis = 0) }
                updateFrame()
                val hoverLayout = sampleText.titleLayout(sample)
                assertEquals(truncates, hoverLayout.hasVisualOverflow)
                assertEquals(!truncates, hoverLayout.getLineEnd(0, visibleEnd = true) == sample.length)
                leave()
                updateFrame()
                assertTrue(!sampleText.titleLayout(sample).hasVisualOverflow, "The title should fit again: $sample")
            }
        }
        mainClock.autoAdvance = true
    }

    private fun verifyMotion(motion: HbMotionPreference, frames: List<TitleMeasure>, shrinking: Boolean) {
        val widths = frames.map { it.width }
        val ends = frames.map { it.visibleEnd }
        val orderedWidths = if (shrinking) widths.sortedDescending() else widths.sorted()
        val orderedEnds = if (shrinking) ends.sortedDescending() else ends.sorted()
        assertEquals(orderedWidths, widths, "Title width changed direction within one transition")
        assertEquals(orderedEnds, ends, "Visible title length changed direction within one transition")
        if (motion == HbMotionPreference.Reduced) {
            assertTrue(frames.drop(1).all { it == frames.last() }, "Reduced motion should snap on the first frame")
        } else {
            assertTrue(widths.distinct().size > 2, "Full motion should render intermediate title widths")
            assertTrue(ends.distinct().size > 2, "Full motion should render intermediate ellipsis positions")
        }
    }

    private fun SemanticsNodeInteraction.measureTitle(): TitleMeasure {
        val layout = titleLayout(title)
        assertTrue(layout.hasVisualOverflow)
        val visibleEnd = layout.getLineEnd(0, visibleEnd = true)
        assertTrue(visibleEnd in 1 until title.length, "The single-line ellipsis should retain visible title text")
        return TitleMeasure(layout.size.width, visibleEnd, bounds().topLeft)
    }

    private fun SemanticsNodeInteraction.titleLayout(expected: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertEquals(expected, layout.layoutInput.text.text)
        assertEquals(1, layout.lineCount)
        assertEquals(TextOverflow.Ellipsis, layout.layoutInput.overflow)
        return layout
    }

    private fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot

    private fun SemanticsNodeInteraction.statusMask(status: SemanticsNodeInteraction): StatusMask {
        val row = bounds()
        val text = status.bounds()
        val pixels = captureToImage().toPixelMap()
        val columns = (text.left - row.left).roundToInt() until (text.right - row.left).roundToInt()
        val rows = (text.top - row.top).roundToInt() until (text.bottom - row.top).roundToInt()
        val background = rows.maxOf { y -> columns.maxOf { x -> pixels.intensity(x, y) } }
        val ink = rows.flatMap { y ->
            columns.mapNotNull { x ->
                val contrast = background - pixels.intensity(x, y)
                if (contrast > .27f) InkPixel(x, y, contrast) else null
            }
        }
        assertTrue(ink.isNotEmpty(), "A fully visible status must supply a glyph mask")
        val first = ink.minOf { it.x }
        val last = ink.maxOf { it.x }
        val quarter = (last - first) / 4
        return StatusMask(
            row.left, background, ink.filter { it.x <= first + quarter }, ink.filter { it.x >= last - quarter },
        )
    }

    private fun assertWholeStatus(mask: StatusMask, frames: List<StatusFrame>, reservedTitleRight: Float) {
        var hasTranslucentFrame = false
        for ((index, frame) in frames.withIndex()) {
            fun contrastAt(edge: List<InkPixel>): Double {
                val contrast = edge.sumOf { pixel ->
                    // Ignore title ink where the resting title shares the status area.
                    if (mask.rowLeft + pixel.x + .5f < frame.titleRight) 0.0
                    else (mask.background - frame.pixels.intensity(pixel.x, pixel.y)).coerceAtLeast(0f).toDouble()
                }
                return contrast / edge.sumOf { it.contrast.toDouble() }
            }
            val left = contrastAt(mask.left)
            val right = contrastAt(mask.right)
            val stronger = maxOf(left, right)
            if (stronger < .33) continue
            assertTrue(
                minOf(left, right) >= stronger * .75,
                "Status glyphs should fade together on frame ${index + 1}: left contrast=$left, right contrast=$right",
            )
            assertTrue(frame.titleRight <= reservedTitleRight + 1f, "The visible status needs its full reserved space")
            if (stronger < .92) hasTranslucentFrame = true
        }
        assertTrue(hasTranslucentFrame, "Full motion should show the entire status in an intermediate-opacity frame")
    }

    private fun PixelMap.intensity(x: Int, y: Int): Float = this[x, y].let { (it.red + it.green + it.blue) / 3f }

    private fun SemanticsNodeInteraction.inkPixels(): IntArray {
        val pixels = captureToImage().toPixelMap()
        return IntArray(pixels.width * pixels.height) { index ->
            pixels[index % pixels.width, index / pixels.width].toArgb()
        }
    }

    private fun reply(status: StepStatus, displayedTitle: String, counter: String? = null): Reply {
        val events = listOf(
            WorkEvent(
                "neighbor", "Read the source", "Read the source", neighborOutput, WorkEventKind.Check,
                StepStatus.Stopped, operation = ToolOperation.OTHER,
            ),
            WorkEvent(
                "tool", displayedTitle, counter ?: displayedTitle, targetOutput, WorkEventKind.Check, status,
                detailsFormat = if (counter == null) DetailFormat.Plain else DetailFormat.Diff,
                operation = ToolOperation.OTHER,
            ),
        )
        val stage = Step("phase", "Проверка вывода", "", StepStatus.Current, events)
        return Reply("reply", "10:00", status = ReplyStatus.Working, steps = listOf(stage))
    }

    private data class TitleMeasure(val width: Int, val visibleEnd: Int, val origin: Offset)

    private data class StatusFrame(val titleRight: Float, val pixels: PixelMap)

    private data class InkPixel(val x: Int, val y: Int, val contrast: Float)

    private data class StatusMask(
        val rowLeft: Float,
        val background: Float,
        val left: List<InkPixel>,
        val right: List<InkPixel>,
    )

    private val sceneTag = "title-space-scene"
    private val bubbleTag = "title-space-bubble"
    private val focusAnchor = "Move keyboard focus from here"
    private val title = "Compare snapshot inventory with the archived manifest before preparing the review summary"
    private val neighborOutput = "First console output remains visible"
    private val targetOutput = "Second console output remains visible"
}

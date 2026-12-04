package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraToolOutputDividerTest {

    @Test
    fun plainOutputDividerFollowsDisclosureResizeAndStatus() = verify(DetailFormat.Plain)

    @Test
    fun codeOutputDividerFollowsDisclosureResizeAndStatus() = verify(DetailFormat.Code)

    @Test
    fun diffOutputDividerFollowsDisclosureResizeAndStatus() = verify(DetailFormat.Diff)

    @Test
    fun touchOutputDividerIsBelowTheDetailCaption() = verify(DetailFormat.Plain, touch = true)

    private fun verify(format: DetailFormat, touch: Boolean = false) = runDesktopComposeUiTest(980, 700) {
        val width = mutableIntStateOf(700)
        val expanded = mutableStateOf(false)
        val status = mutableStateOf(StepStatus.Current)
        val sample = when (format) {
            DetailFormat.Plain -> Sample("Plain output marker", "Plain output marker", "Output details")
            DetailFormat.Code -> Sample(
                "7: val divider = true\n8: val count = 2", "divider-sample.kt", "divider-sample.kt",
            )
            DetailFormat.Diff -> Sample("--- a/sample.kt\n+++ b/sample.kt\n-old\n+new", "b/sample.kt", "sample.kt")
            else -> error("Unsupported test format: $format")
        }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(pixelDensity)) {
                HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                    Box(Modifier.fillMaxSize().testTag("divider-scene")) {
                        Box(Modifier.width(with(LocalDensity.current) { width.intValue.toDp() })) {
                            AuroraAgentMessage(
                                reply(format, sample, status.value), expanded = false,
                                expandedSteps = setOf("reply/phase"),
                                expandedEvents = if (expanded.value) setOf("reply/phase/tool") else emptySet(),
                                touch = touch, onAction = { action ->
                                    if (action is AiStudioAction.ToggleWorkEvent) expanded.value = !expanded.value
                                },
                            )
                        }
                    }
                }
            }
        }
        val scene = onNodeWithTag("divider-scene")
        val row = onNode(hasText(title) and hasClickAction())
        val toolbar = if (touch) onNodeWithText(sample.caption, useUnmergedTree = true)
        else onNodeWithContentDescription("Копировать вывод")
        val body = onNodeWithText(sample.bodyMarker, substring = true, useUnmergedTree = true)
        fun toggleOutput() = row.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        val collapsed = scene.captureToImage().toPixelMap()
        toggleOutput()
        waitUntil(timeoutMillis = 3_000) {
            onAllNodesWithText(sample.bodyMarker, substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        fun dividerRegion(): DividerRegion {
            val headerBounds = toolbar.fetchSemanticsNode().boundsInRoot
            val bodyBounds = body.fetchSemanticsNode().boundsInRoot
            assertTrue(headerBounds.bottom <= bodyBounds.top)
            return DividerRegion(
                startX = bodyBounds.left.toInt() + 8,
                endX = headerBounds.right.toInt() - 8,
                headerBottom = if (touch) bodyBounds.top.toInt() else headerBounds.bottom.toInt(),
                bodyTop = bodyBounds.top.toInt(),
            )
        }
        fun assertUnderToolbar(image: PixelMap, region: DividerRegion) {
            val span = region.endX - region.startX
            assertTrue(span >= 100)
            assertTrue(region.headerBottom <= region.bodyTop)
            val found = image.dividerRows(region)
            assertEquals((region.headerBottom - pixelDensity.toInt() until region.headerBottom).toList(), found,
                "Expected exactly one continuous separator between toolbar and body for $format (touch=$touch)")
        }

        val opened = dividerRegion()
        assertEquals(emptyList(), collapsed.dividerRows(opened))
        assertUnderToolbar(scene.captureToImage().toPixelMap(), opened)

        mainClock.autoAdvance = false
        val widths = listOf(699, 698, 697, 696, 697, 698, 699, 700)
        for (next in widths) {
            runOnIdle {
                width.intValue = next
                status.value = if (next < 698) StepStatus.Done else StepStatus.Failed
            }
            mainClock.advanceTimeByFrame()
            val region = dividerRegion()
            assertEquals(opened.headerBottom, region.headerBottom)
            assertUnderToolbar(scene.captureToImage().toPixelMap(), region)
        }
        fun disclosureFrames(): List<List<Int>> {
            toggleOutput()
            return List(20) {
                mainClock.advanceTimeByFrame()
                scene.captureToImage().toPixelMap().dividerRows(opened)
            }
        }
        val expectedRows = (opened.headerBottom - pixelDensity.toInt() until opened.headerBottom).toList()
        val closing = disclosureFrames()
        assertTrue(closing.flatten().all { it in expectedRows })
        assertTrue(closing.last().isEmpty())
        assertTrue(closing.dropWhile { it.isNotEmpty() }.all { it.isEmpty() })
        toolbar.assertDoesNotExist()

        val opening = disclosureFrames()
        assertTrue(opening.flatten().all { it in expectedRows })
        assertEquals(expectedRows, opening.last())
        assertTrue(opening.dropWhile { it.isEmpty() }.all { it.isNotEmpty() })
        mainClock.autoAdvance = true
    }

    private fun PixelMap.dividerRows(region: DividerRegion): List<Int> =
        (region.headerBottom - 3..region.bodyTop + 1).filter { y ->
            (region.startX until region.endX).all { x -> this[x, y].toArgb() == HbAuroraColors.WorkDivider.toArgb() }
        }

    private fun reply(format: DetailFormat, sample: Sample, status: StepStatus): Reply {
        val event = WorkEvent(
            "tool", title, if (format == DetailFormat.Diff) "+1 −1" else "Inspect details", sample.details,
            WorkEventKind.File, status, detailLabel = sample.caption, detailsFormat = format,
            operation = if (format == DetailFormat.Diff) ToolOperation.EDIT else ToolOperation.READ,
        )
        val stage = Step("phase", "Проверка вывода", "", StepStatus.Current, listOf(event))
        return Reply("reply", "10:00", status = ReplyStatus.Working, steps = listOf(stage))
    }

    private data class Sample(val details: String, val bodyMarker: String, val caption: String)
    private data class DividerRegion(val startX: Int, val endX: Int, val headerBottom: Int, val bodyTop: Int)

    private val pixelDensity = 2f
    private val title = "Inspect the fixture output while preserving the toolbar and body layout"
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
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
internal class AuroraToolTitleTest {

    @Test
    fun desktopTitleStaysOnOneLineAcrossExpansionResizeAndStatus() = runDesktopComposeUiTest(1100, 900) {
        val width = mutableIntStateOf(701)
        val status = mutableStateOf(StepStatus.Current)
        val expanded = mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(motion = HbMotionPreference.Full) {
                    Box(Modifier.width(with(LocalDensity.current) { width.intValue.toDp() })) {
                        AuroraAgentMessage(
                            reply(status.value, longTitle), expanded = false, expandedSteps = setOf("reply/phase"),
                            expandedEvents = if (expanded.value) setOf("reply/phase/tool") else emptySet(),
                            touch = false, onAction = { action ->
                                if (action is AiStudioAction.ToggleWorkEvent) expanded.value = !expanded.value
                            }, modifier = Modifier.testTag("reply-bubble"),
                        )
                    }
                }
            }
        }
        val inBubble = hasAnyAncestor(hasTestTag("reply-bubble"))
        val title = onNode(hasText(longTitle) and inBubble, useUnmergedTree = true)
        assertSingleLineTitle(title)
        val collapsedTitleHeight = title.fetchSemanticsNode().boundsInRoot.height
        onNodeWithText(longTitle).performClick()
        val body = onNodeWithText(output, useUnmergedTree = true).assertExists()
        val copy = onNodeWithContentDescription("Копировать вывод").assertExists()
        val bodyTop = body.fetchSemanticsNode().boundsInRoot.top
        val copyTop = copy.fetchSemanticsNode().boundsInRoot.top

        mainClock.autoAdvance = false
        title.performMouseInput { moveTo(center, delayMillis = 0) }
        val widths = listOf(700, 699, 698, 697, 696, 697, 698, 699, 700, 701)
        for (next in widths) {
            runOnIdle {
                width.intValue = next
                if (next == 697) status.value = StepStatus.Done
                if (next == 699) status.value = StepStatus.Failed
            }
            mainClock.advanceTimeByFrame()
            assertSingleLineTitle(title)
            assertEquals(collapsedTitleHeight, title.fetchSemanticsNode().boundsInRoot.height)
            assertEquals(bodyTop, body.fetchSemanticsNode().boundsInRoot.top)
            assertEquals(copyTop, copy.fetchSemanticsNode().boundsInRoot.top)
        }
        mainClock.autoAdvance = true
        waitUntil(timeoutMillis = 3_000) {
            onAllNodes(hasText(longTitle) and !inBubble, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun touchTitleStaysOnOneLineAndDistinctPreviewRemainsVisible() = runDesktopComposeUiTest(480, 600) {
        val duplicateSummary = mutableStateOf(false)
        val expanded = mutableStateOf(false)
        val preview = "Metadata was collected"
        setContent {
            HbTheme {
                AuroraAgentMessage(
                    reply(StepStatus.Done, if (duplicateSummary.value) longTitle else preview),
                    expanded = false, expandedSteps = setOf("reply/phase"),
                    expandedEvents = if (expanded.value) setOf("reply/phase/tool") else emptySet(),
                    touch = true, onAction = { action ->
                        if (action is AiStudioAction.ToggleWorkEvent) expanded.value = !expanded.value
                    },
                )
            }
        }
        val title = onNodeWithText(longTitle, useUnmergedTree = true)
        assertSingleLineTitle(title)
        onNodeWithText(preview, useUnmergedTree = true).assertExists()
        onNodeWithText(longTitle).performClick()
        onNodeWithText(output, useUnmergedTree = true).assertExists()
        assertSingleLineTitle(title)
        runOnIdle { duplicateSummary.value = true }
        assertEquals(1, onAllNodesWithText(longTitle, useUnmergedTree = true).fetchSemanticsNodes().size)
        onNodeWithText(output, useUnmergedTree = true).assertExists()
    }

    private fun assertSingleLineTitle(node: SemanticsNodeInteraction) {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertEquals(longTitle, layout.layoutInput.text.text)
        assertEquals(1, layout.lineCount)
        assertEquals(TextOverflow.Ellipsis, layout.layoutInput.overflow)
        assertTrue(layout.hasVisualOverflow)
    }

    private fun reply(status: StepStatus, summary: String): Reply {
        val event = WorkEvent("tool", longTitle, summary, output, WorkEventKind.Check, status,
            operation = ToolOperation.OTHER)
        return Reply("reply", "10:00", status = ReplyStatus.Working,
            steps = listOf(Step("phase", "Работа по запросу", "", StepStatus.Current, listOf(event))))
    }

    private val longTitle =
        "Narrow Charlie: Compare snapshot inventory with the archived manifest before preparing the review summary"
    private val output = "Inventory report complete"
}

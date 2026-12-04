package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraWorkResultSpacingTest {

    @Test
    fun desktopKeepsOneGapAfterPlainSummaryWithTrailingLineBreaks() = verify(
        touch = false, source = "Промежуточный итог\n$SummaryTail\n\n",
    )

    @Test
    fun desktopKeepsOneGapAfterTheLastMarkdownParagraph() = verify(
        touch = false, source = "Первый **важный** абзац резюме.\r\n\r\n$SummaryTail\r\n\r\n",
    )

    @Test
    fun touchKeepsTheExternalGapWithTheLargerStageTarget() = verify(
        touch = true, source = "Промежуточный итог\n$SummaryTail\n\n",
    )

    private fun verify(touch: Boolean, source: String) = runDesktopComposeUiTest(1080, 860) {
        val density = Density(2f)
        val margin = with(density) { HbAuroraLayout.Space.roundToPx() }
        val reply = mutableStateOf(reply(source.trimEnd('\r', '\n')))
        val expanded = mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                HbTheme(
                    fontFamily = HbAuroraFont(), motion = HbMotionPreference.Reduced,
                    density = if (touch) HbDensity.Touch else HbDensity.Dense,
                ) {
                    AuroraWorkTimeline(
                        reply.value, if (expanded.value) setOf("reply/next") else emptySet(), emptySet(),
                        touch = touch,
                        onAction = { if (it is AiStudioAction.ToggleStep) expanded.value = !expanded.value },
                        modifier = Modifier.width(500.dp),
                    )
                }
            }
        }
        fun summary(lastLine: String = SummaryTail): SemanticsNodeInteraction {
            waitUntil(timeoutMillis = 3_000) {
                onAllNodesWithText(lastLine, substring = true, useUnmergedTree = true)
                    .fetchSemanticsNodes().size == 1
            }
            return onNodeWithText(lastLine, substring = true, useUnmergedTree = true)
        }

        val title = onNodeWithText(NextTitle, useUnmergedTree = true)
        val control = onNode(hasText(NextTitle) and hasClickAction())
        val withoutTrailingBreaks = summary().spacingBefore(title, title, SummaryTail)
        runOnIdle { reply.value = reply(source) }
        val current = summary().spacingBefore(title, title, SummaryTail)
        assertEquals(withoutTrailingBreaks, current)
        runOnIdle {
            val previous = reply.value
            reply.value = previous.copy(
                status = ReplyStatus.Completed,
                steps = previous.steps.map { it.copy(status = StepStatus.Done) },
            )
        }
        control.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Свёрнуто"))
        val closed = summary().spacingBefore(title, control, SummaryTail)
        control.performClick()
        control.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Развёрнуто"))
        onNodeWithText(NextTool, substring = true).assertExists()
        val open = summary().spacingBefore(title, control, SummaryTail)

        for ((stage, gap) in listOf("current" to current, "closed" to closed, "open" to open)) {
            assertEquals(gap.lastTextLine + 1, gap.lineCount, "$stage layout has extra lines: $gap")
            assertEquals(margin, gap.structuralGap, "$stage gap to the next row")
            val expectedTextGap = margin + gap.titleInset + withoutTrailingBreaks.lineRemainder
            assertEquals(expectedTextGap, gap.textGap, "$stage text gap")
        }
        assertEquals(0, current.titleInset)
        assertEquals(closed, open)
    }

    @Test
    fun trailingStreamBreaksHoldTheHeadingUntilTheNextParagraphArrives() = runDesktopComposeUiTest(900, 700) {
        val source = "Промежуточный итог\n$SummaryTail"
        val reply = mutableStateOf(reply(source))
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                AuroraWorkTimeline(
                    reply.value, emptySet(), emptySet(), touch = false, onAction = {},
                    modifier = Modifier.width(460.dp),
                )
            }
        }
        val title = onNodeWithText(NextTitle, useUnmergedTree = true)
        val summary = onNodeWithText(SummaryTail, substring = true, useUnmergedTree = true)
        val before = summary.spacingBefore(title, title, SummaryTail)
        mainClock.autoAdvance = false
        try {
            for (tail in listOf("\n", "\n\n")) {
                runOnIdle { reply.value = reply(source + tail) }
                repeat(4) {
                    mainClock.advanceTimeByFrame()
                    val waiting = summary.spacingBefore(title, title, SummaryTail)
                    assertEquals(before, waiting, "Trailing breaks moved the next stage on frame $it")
                }
            }
        } finally {
            mainClock.autoAdvance = true
        }

        val newParagraph = "Настоящее продолжение резюме"
        val extended = "$source\n\n$newParagraph"
        runOnIdle { reply.value = reply(extended) }
        val continuation = onNodeWithText(newParagraph, substring = true, useUnmergedTree = true)
        val layout = continuation.textLayout()
        assertEquals(extended, layout.layoutInput.text.text)
        assertEquals(before.lastTextLine + 2, layout.getLineForOffset(extended.indexOf(newParagraph)))
        val settled = continuation.spacingBefore(title, title, newParagraph)
        assertTrue(settled.textBottom > before.textBottom)
        assertEquals(settled.textBottom - before.textBottom, settled.rowTop - before.rowTop)
        assertEquals(before.textGap, settled.textGap)
    }

    private fun SemanticsNodeInteraction.spacingBefore(
        title: SemanticsNodeInteraction, row: SemanticsNodeInteraction, tail: String,
    ): Gap {
        val layout = textLayout()
        val tailStart = layout.layoutInput.text.text.lastIndexOf(tail)
        assertTrue(tailStart >= 0)
        val line = layout.getLineForOffset(tailStart + tail.lastIndex)
        val resultBounds = fetchSemanticsNode().boundsInRoot
        val lastLineBottom = layout.getLineBottom(line)
        return Gap(
            lastTextLine = line,
            lineCount = layout.lineCount,
            lastLineBottom = lastLineBottom,
            paragraphHeight = layout.size.height,
            paragraphTop = resultBounds.top.roundToInt(),
            paragraphBottom = resultBounds.bottom.roundToInt(),
            rowTop = row.fetchSemanticsNode().boundsInRoot.top.roundToInt(),
            titleTop = title.fetchSemanticsNode().boundsInRoot.top.roundToInt(),
        )
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private fun reply(source: String) = Reply(
        "reply", "12:00", steps = listOf(
            Step("previous", "Первый этап", "", StepStatus.Done, result = source),
            Step(
                "next", NextTitle, "", StepStatus.Current,
                events = listOf(
                    WorkEvent(
                        "first", NextTool, "Чтение файлов", "", WorkEventKind.Check, StepStatus.Done,
                        operation = ToolOperation.EXECUTE, command = NextTool,
                    ),
                    WorkEvent(
                        "second", "SECOND TOOL", "Проверка", "", WorkEventKind.Check, StepStatus.Done,
                        operation = ToolOperation.EXECUTE, command = "cat fixture.txt",
                    ),
                ),
            ),
        ),
    )

    private data class Gap(
        val lastTextLine: Int,
        val lineCount: Int,
        val lastLineBottom: Float,
        val paragraphHeight: Int,
        val paragraphTop: Int,
        val paragraphBottom: Int,
        val rowTop: Int,
        val titleTop: Int,
    ) {

        val textBottom: Int get() = paragraphTop + ceil(lastLineBottom).toInt()
        val lineRemainder: Int get() = paragraphBottom - textBottom
        val structuralGap: Int get() = rowTop - paragraphBottom
        val titleInset: Int get() = titleTop - rowTop
        val textGap: Int get() = titleTop - textBottom
    }

    private companion object {
        const val SummaryTail = "Последняя строка резюме"
        const val NextTitle = "Следующий этап работы"
        const val NextTool = "ls fixtures"
    }
}

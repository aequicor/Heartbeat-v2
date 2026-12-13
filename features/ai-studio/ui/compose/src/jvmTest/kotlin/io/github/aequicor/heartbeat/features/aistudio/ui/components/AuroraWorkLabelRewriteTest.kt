package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraWorkLabelRewriteTest {

    @Test
    fun rewrittenToolTitleUpdatesInPlace() = runDesktopComposeUiTest(1000, 760) {
        val title = mutableStateOf(toolTitle)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                    Box(Modifier.width(420.dp).testTag(sceneTag)) {
                        AuroraAgentMessage(
                            reply(title.value, StepStatus.Current), expanded = false,
                            expandedSteps = setOf("reply/phase"), expandedEvents = emptySet(),
                            touch = false, onAction = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        onNode(titleNode(toolTitle), useUnmergedTree = true).assertExists()
        mainClock.autoAdvance = false
        runOnIdle { title.value = rewrittenTitle }
        mainClock.advanceTimeBy(80)
        val label = onNode(titleNode(rewrittenTitle), useUnmergedTree = true)
        val early = label.captureToImage().toPixelMap()
        mainClock.advanceTimeBy(600)
        mainClock.advanceTimeByFrame()
        val settled = label.captureToImage().toPixelMap()
        mainClock.autoAdvance = true
        assertFalse(
            early.differsFrom(settled),
            "A rewritten tool title must not animate: the label is redrawn glyph by glyph every frame",
        )
    }

    @Test
    fun appendedToolTitleStillRevealsTheNewTail() = runDesktopComposeUiTest(1000, 760) {
        val title = mutableStateOf(toolTitle)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                    Box(Modifier.width(420.dp).testTag(sceneTag)) {
                        AuroraAgentMessage(
                            reply(title.value, StepStatus.Current), expanded = false,
                            expandedSteps = setOf("reply/phase"), expandedEvents = emptySet(),
                            touch = false, onAction = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        runOnIdle { title.value = toolTitle + " with the manifest" }
        mainClock.advanceTimeByFrame()
        val appended = toolTitle + " with the manifest"
        val early = onNode(titleNode(appended), useUnmergedTree = true).inkAmount()
        mainClock.advanceTimeBy(600)
        mainClock.advanceTimeByFrame()
        val settled = onNode(titleNode(appended), useUnmergedTree = true).inkAmount()
        mainClock.autoAdvance = true
        assertTrue(
            early <= settled * 0.9f,
            "An appended title tail must stay on the reveal fade: early=$early, settled=$settled",
        )
    }

    @Test
    fun reasoningTitleUpdatesOnStatusChange() = runDesktopComposeUiTest(1000, 760) {
        val status = mutableStateOf(StepStatus.Done)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = HbMotionPreference.Full) {
                    Box(Modifier.width(420.dp).testTag(sceneTag)) {
                        AuroraAgentMessage(
                            reasoningReply(status.value), expanded = false,
                            expandedSteps = setOf("reply/phase"), expandedEvents = emptySet(),
                            touch = false, onAction = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        onNode(titleNode("Размышления"), useUnmergedTree = true).assertExists()
        mainClock.autoAdvance = false
        runOnIdle { status.value = StepStatus.Failed }
        mainClock.advanceTimeBy(80)
        val title = onNode(titleNode("Разбор вариантов"), useUnmergedTree = true)
        val early = title.captureToImage().toPixelMap()
        mainClock.advanceTimeBy(600)
        mainClock.advanceTimeByFrame()
        val settled = title.captureToImage().toPixelMap()
        mainClock.autoAdvance = true
        assertFalse(
            early.differsFrom(settled),
            "A reasoning title must be replaced in place after the status change",
        )
    }

    @Test
    fun rewrittenReasoningSubtitleUpdatesImmediately() = checkReasoningSubtitle(HbMotionPreference.Full)

    @Test
    fun reducedMotionUpdatesReasoningSubtitleImmediately() = checkReasoningSubtitle(HbMotionPreference.Reduced)

    private fun checkReasoningSubtitle(motion: HbMotionPreference) = runDesktopComposeUiTest(1000, 760) {
        val summary = mutableStateOf(reasoningSummary)
        val replacement = "The next check narrows the remaining options."
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = motion) {
                    Box(Modifier.width(420.dp).testTag(sceneTag)) {
                        AuroraAgentMessage(
                            reasoningReply(StepStatus.Done, summary.value), expanded = false,
                            expandedSteps = setOf("reply/phase"), expandedEvents = emptySet(),
                            touch = false, onAction = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
        onNode(titleNode(reasoningSummary), useUnmergedTree = true).assertExists()
        mainClock.autoAdvance = false
        runOnIdle { summary.value = replacement }
        mainClock.advanceTimeBy(80)
        val label = onNode(titleNode(replacement), useUnmergedTree = true)
        val early = label.captureToImage().toPixelMap()
        mainClock.advanceTimeBy(600)
        val settled = label.captureToImage().toPixelMap()
        mainClock.autoAdvance = true
        assertFalse(early.differsFrom(settled), "A rewritten reasoning subtitle must not animate")
    }

    private fun titleNode(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(sceneTag))

    private fun PixelMap.differsFrom(other: PixelMap): Boolean {
        return (0 until minOf(height, other.height)).any { y ->
            (0 until minOf(width, other.width)).any { x ->
                kotlin.math.abs(intensity(x, y) - other.intensity(x, y)) > 0.1f
            }
        }
    }

    private fun SemanticsNodeInteraction.inkAmount(): Float {
        val pixels = captureToImage().toPixelMap()
        val background = pixels.maxIntensity()
        return pixels.inkContrast(background)
    }

    private fun PixelMap.maxIntensity(): Float =
        (0 until width).maxOf { x -> (0 until height).maxOf { y -> intensity(x, y) } }

    private fun PixelMap.inkContrast(background: Float): Float =
        (0 until width).sumOf { x ->
            (0 until height).sumOf { y -> (background - intensity(x, y)).coerceAtLeast(0f).toDouble() }
        }.toFloat()

    private fun PixelMap.intensity(x: Int, y: Int): Float = this[x, y].let { (it.red + it.green + it.blue) / 3f }

    private fun reply(title: String, status: StepStatus) = Reply(
        "reply", "10:00", status = ReplyStatus.Working,
        steps = listOf(
            Step(
                "phase", "Работа по запросу", "", StepStatus.Current,
                listOf(
                    WorkEvent(
                        "tool", title, "Inventory report complete", output, WorkEventKind.Check, status,
                        detailsFormat = DetailFormat.Plain, operation = ToolOperation.OTHER,
                    ),
                ),
            ),
        ),
    )

    private fun reasoningReply(status: StepStatus, summary: String = reasoningSummary) = Reply(
        "reply", "10:00", status = ReplyStatus.Working,
        steps = listOf(
            Step(
                "phase", "Работа по запросу", "", StepStatus.Current,
                listOf(
                    WorkEvent(
                        "thought", "Разбор вариантов", summary, reasoningSummary, WorkEventKind.Thinking, status,
                        detailsFormat = DetailFormat.Plain, operation = ToolOperation.THINK,
                    ),
                ),
            ),
        ),
    )

    private val sceneTag = "work-label-rewrite-scene"
    private val toolTitle = "Compare snapshot inventory"
    private val rewrittenTitle = "Reconcile the archived manifest with the review summary"
    private val reasoningSummary = "The engine weighed the options before answering."
    private val output = "Console output remains visible"
}

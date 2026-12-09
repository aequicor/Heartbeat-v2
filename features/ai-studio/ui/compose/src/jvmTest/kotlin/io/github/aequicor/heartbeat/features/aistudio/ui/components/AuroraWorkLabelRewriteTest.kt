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
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraWorkLabelRewriteTest {

    @Test
    fun rewrittenToolTitlePaintsWithoutTheRevealFade() = runDesktopComposeUiTest(1000, 760) {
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
        mainClock.advanceTimeByFrame()
        val early = onNode(titleNode(rewrittenTitle), useUnmergedTree = true).inkAmount()
        mainClock.advanceTimeBy(600)
        mainClock.advanceTimeByFrame()
        val settled = onNode(titleNode(rewrittenTitle), useUnmergedTree = true).inkAmount()
        mainClock.autoAdvance = true
        assertTrue(
            early >= settled * 0.9f,
            "A rewritten title must swap in place instead of fading from the initial reveal opacity: " +
                "early=$early, settled=$settled",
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
    fun reasoningTitleSwapPaintsWithoutTheRevealFade() = runDesktopComposeUiTest(1000, 760) {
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
        mainClock.advanceTimeByFrame()
        val early = onNode(titleNode("Разбор вариантов"), useUnmergedTree = true).inkAmount()
        mainClock.advanceTimeBy(600)
        mainClock.advanceTimeByFrame()
        val settled = onNode(titleNode("Разбор вариантов"), useUnmergedTree = true).inkAmount()
        mainClock.autoAdvance = true
        assertTrue(
            early >= settled * 0.9f,
            "The reasoning title flip must swap in place instead of blinking: early=$early, settled=$settled",
        )
    }

    private fun titleNode(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(sceneTag))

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

    private fun reasoningReply(status: StepStatus) = Reply(
        "reply", "10:00", status = ReplyStatus.Working,
        steps = listOf(
            Step(
                "phase", "Работа по запросу", "", StepStatus.Current,
                listOf(
                    WorkEvent(
                        "thought", "Разбор вариантов", "The engine weighed the options before answering.",
                        "The engine weighed the options before answering.", WorkEventKind.Thinking, status,
                        detailsFormat = DetailFormat.Plain, operation = ToolOperation.THINK,
                    ),
                ),
            ),
        ),
    )

    private val sceneTag = "work-label-rewrite-scene"
    private val toolTitle = "Compare snapshot inventory"
    private val rewrittenTitle = "Reconcile the archived manifest with the review summary"
    private val output = "Console output remains visible"
}

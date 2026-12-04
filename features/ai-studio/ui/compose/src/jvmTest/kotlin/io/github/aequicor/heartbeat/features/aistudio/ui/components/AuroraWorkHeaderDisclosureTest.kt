package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraWorkHeaderDisclosureTest {

    @Test
    fun keepsTheHeaderVisibleAndResizesItSmoothlyWithWorkHistory() = verify(HbMotionPreference.Full)

    @Test
    fun keepsTheHeaderVisibleWithReducedMotion() = verify(HbMotionPreference.Reduced)

    @Test
    fun openingWorkAtTheTailOfOverflowingHistoryKeepsTheHeaderAnchored() =
        verify(HbMotionPreference.Full, overflow = true)

    private fun verify(motion: HbMotionPreference, overflow: Boolean = false) = runDesktopComposeUiTest(1000, 760) {
        val opened = mutableStateOf(false)
        val list = LazyListState()
        val reply = Reply(
            "reply", "13:48", status = ReplyStatus.Completed, text = Answer, promptId = "prompt",
            steps = listOf(Step("archived", "Завершённый этап", "", StepStatus.Done, result = Work)),
        )
        val prompt = if (overflow) {
            List(32) { "Сверь предыдущие результаты работы." }.joinToString("\n")
        } else "Проверь ход работы."
        val history = AiStudioScreenState(
            loading = false, messages = listOf(reply, User("prompt", "13:47", prompt)),
        )
        val live = MutableStateFlow(LiveText())
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(appearance = HbAppearance.Light, motion = motion, fontFamily = HbAuroraFont()) {
                    HbDesktopFocusIndication(Modifier.fillMaxSize().background(Color(0xFFE6F3D9)).testTag(Scene)) {
                        AuroraHistory(
                            history.copy(expandedWork = if (opened.value) setOf(reply.id) else emptySet()),
                            live, list, touch = false,
                            onAction = { if (it is AiStudioAction.ToggleWork) opened.value = !opened.value },
                            padding = PaddingValues(top = 64.dp, bottom = 16.dp),
                            readingWidth = 470.dp, viewportHeight = 380.dp,
                        )
                    }
                }
            }
        }

        val scene = onNodeWithTag(Scene)
        val answer = onNodeWithText(Answer, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        if (overflow) {
            runOnIdle {
                assertTrue(list.canScrollForward && !list.canScrollBackward, "Fixture must overflow at the tail")
                assertTrue(answer.bottom > list.layoutInfo.viewportSize.height / 2, "Reply must be in the lower half")
            }
        }
        scene.performMouseInput { moveTo(answer.center, delayMillis = 0) }
        mainClock.advanceTimeBy(900)
        val reference = assertNotNull(
            scene.captureToImage().toPixelMap().workHeader(), "Hover did not expose the header",
        )
        assertTrue(reference.titleInk > 60)
        assertTrue(reference.chevronInk > 8)
        fun clickHeader(frame: Header) {
            val clickAt = Offset(frame.left + 28f, frame.top + frame.height / 2f)
            scene.performMouseInput {
                moveTo(clickAt, delayMillis = 0)
                click(clickAt)
            }
        }
        fun track(phase: String): List<Header> = List(25) { index ->
            if (index > 0) mainClock.advanceTimeByFrame()
            val label = "$phase frame ${index + 1}"
            val frame = assertNotNull(scene.captureToImage().toPixelMap().workHeader(), "Header disappeared on $label")
            assertEquals(reference.height, frame.height, "Header background height on $label")
            assertTrue(frame.titleInk >= reference.titleInk * .9f, "Title lost ink on $label")
            assertTrue(frame.chevronInk >= reference.chevronInk / 2, "Chevron vanished on $label")
            frame
        }

        mainClock.autoAdvance = false
        try {
            clickHeader(reference)
            runOnIdle { assertTrue(opened.value, "Clicking the visible header must open the history") }
            val opening = listOf(reference) + track("opening")
            onNodeWithText(Work, useUnmergedTree = true).assertExists()
            if (overflow) {
                val positions = opening.map(Header::top)
                assertTrue(positions.all { it == reference.top }, "Header jumped at the viewport tail: $positions")
            }

            clickHeader(opening.last())
            runOnIdle { assertTrue(!opened.value, "Clicking the header again must close the history") }
            val closing = listOf(opening.last()) + track("closing")
            onNodeWithText(Work, useUnmergedTree = true).assertDoesNotExist()

            assertTrue(opening.last().width > reference.width, "The work fixture must need a wider surface")
            assertEquals(reference.width, closing.last().width)
            if (motion == HbMotionPreference.Full) {
                assertWidthMotion(opening, expanding = true)
                assertWidthMotion(closing, expanding = false)
            }
        } finally {
            mainClock.autoAdvance = true
        }
    }

    private fun assertWidthMotion(frames: List<Header>, expanding: Boolean) {
        val widths = frames.map(Header::width)
        val changes = widths.zipWithNext { a, b -> b - a }
        val direction = if (expanding) 1 else -1
        assertTrue(widths.distinct().size >= 4, "The header changed width in too few frames: $widths")
        assertTrue(changes.all { it * direction >= 0 }, "The header reversed during disclosure: $widths")
        assertTrue(changes.maxOf(::abs) < abs(widths.last() - widths.first()) / 2, "The header snapped: $widths")
    }

    private fun PixelMap.workHeader(): Header? {
        val access = HbAuroraColors.WorkAccess.toArgb()
        val hover = HbAuroraColors.WorkAccessHover.toArgb()
        fun isBackground(x: Int, y: Int): Boolean {
            val color = this[x, y].toArgb()
            return color == access || color == hover
        }
        fun isHeaderRow(y: Int): Boolean = (0 until width).count { isBackground(it, y) } >= 80
        val top = (0 until height).firstOrNull(::isHeaderRow) ?: return null
        val bottom = (top + 1 until height).firstOrNull { !isHeaderRow(it) } ?: height
        val center = (top + bottom) / 2
        val left = (0 until width).first { isBackground(it, center) }
        val right = (0 until width).last { isBackground(it, center) }

        fun countInk(horizontal: IntRange): Int = (top until bottom).sumOf { y ->
            horizontal.count { x -> this[x, y].red < .62f && this[x, y].green < .62f }
        }
        // At 2× the 16dp icon is within the first 48px; the label starts after the next 8dp gap.
        val chevron = countInk((left + 10)..minOf(left + 53, right))
        val title = countInk((left + 55) until right)
        return Header(left, top, right - left + 1, bottom - top, chevron, title)
    }

    private data class Header(
        val left: Int, val top: Int, val width: Int, val height: Int, val chevronInk: Int, val titleInk: Int,
    )

    private companion object {
        const val Scene = "work history scene"
        const val Answer = "Задача выполнена, итоговая версия готова."
        const val Work = "Проверил текущую версию и сверил результаты."
    }
}

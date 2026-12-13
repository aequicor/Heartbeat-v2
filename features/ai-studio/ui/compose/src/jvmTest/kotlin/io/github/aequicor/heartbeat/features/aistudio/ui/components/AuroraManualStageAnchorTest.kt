package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraManualStageAnchorTest {

    @Test
    fun anchorsTheGroupAndPreviousPromptEachFrameAtTheTail() = verifyDisclosure(duringHandoff = false)

    @Test
    fun anchorsRapidDisclosuresAndKeepsInterimVisibleWhileTheNextStageArrives() =
        verifyDisclosure(duringHandoff = true)

    @Test
    fun showsMarkersForEachVisibleToolWhenACompletedStageIsReopened() =
        verifyDisclosure(duringHandoff = true, checkToolMarkers = true)

    @Test
    fun holdsAnchorAndVisibleMarkersWhenNewToolsArriveDuringRapidDisclosures() =
        verifyDisclosure(duringHandoff = true, checkToolMarkers = true, incomingToolBurst = true)

    @Test
    fun holdsScrolledAnchorFromTheFirstAutomaticHandoffFrameThroughRapidDisclosures() =
        verifyDisclosure(duringHandoff = true, checkToolMarkers = true, incomingToolBurst = true, scrolled = true)

    private fun verifyDisclosure(
        duringHandoff: Boolean,
        checkToolMarkers: Boolean = false,
        incomingToolBurst: Boolean = false,
        scrolled: Boolean = false,
    ) = runDesktopComposeUiTest(
        1000, when {
            incomingToolBurst -> 1320
            duringHandoff -> 1000
            else -> 760
        },
    ) {
        val open = mutableStateOf(false)
        val initialOffset = if (scrolled) 110 else 0
        val list = LazyListState(firstVisibleItemScrollOffset = initialOffset)
        val liveText = MutableStateFlow(LiveText())
        val first = if (duringHandoff) console("a1", "printf 'first'", FirstOutput)
        else event("a1", FirstTool)
        val second = if (duringHandoff) console("a2", "printf 'second'", SecondOutput)
        else event("a2", "Проверочный инструмент два")
        val commands = (1..3).map { "printf 'AUTOCOLLAPSE_A$it'" }
        val newCommands = (1..3).map { "printf 'AUTOCOLLAPSE_B$it'" }
        val events = if (checkToolMarkers) commands.mapIndexed { index, command ->
            val number = index + 1
            val firstLine = "Проверочный вывод A$number"
            val output = if (incomingToolBurst) firstLine else "$firstLine\nВторая строка A$number"
            console("a$number", command, output)
        } else listOf(first, second)
        val stage = Step(
            "a", Group, "", StepStatus.Done, events, Result,
        )
        val active = Step(
            "b", "Следующий этап", "", StepStatus.Current,
            events = if (incomingToolBurst) listOf(console("b1", newCommands[0], "").copy(status = StepStatus.Current))
            else listOf(event("b1", "Текущая работа", StepStatus.Current)),
        )
        val reply = mutableStateOf(Reply(
            "reply", "13:48", status = ReplyStatus.Working, promptId = "prompt",
            steps = if (duringHandoff) listOf(stage.copy(status = StepStatus.Current, result = null))
            else listOf(stage, active),
        ))
        val older = List(32) { "Сверь предыдущие результаты работы." }.joinToString("\n")
        val history = AiStudioScreenState(
            loading = false,
            messages = listOf(User("prompt", "13:47", Prompt), User("old", "13:46", older)),
            expandedEvents = if (checkToolMarkers && !incomingToolBurst) setOf("reply/a/a2")
            else setOf("reply/a/a1", "reply/a/a2"),
        )
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(Scale)) {
                HbTheme(
                    appearance = HbAppearance.Light,
                    motion = HbMotionPreference.Full,
                    fontFamily = HbAuroraFont(),
                ) {
                    Box(Modifier.fillMaxSize().testTag(Scene)) {
                        AuroraHistory(
                            history.copy(
                                live = reply.value,
                                expandedSteps = if (open.value) setOf("reply/a") else emptySet(),
                            ),
                            liveText, list, touch = false,
                            onAction = { if (it is AiStudioAction.ToggleStep) open.value = !open.value },
                            padding = PaddingValues(top = 64.dp, bottom = when {
                                incomingToolBurst -> 196.dp + (initialOffset / Scale).dp
                                duringHandoff -> 64.dp
                                else -> 16.dp
                            }),
                            readingWidth = 470.dp,
                            viewportHeight = when {
                                incomingToolBurst -> 660.dp
                                duringHandoff -> 500.dp
                                else -> 380.dp
                            },
                        )
                    }
                }
            }
        }

        val scene = onNodeWithTag(Scene)
        val control = onNode(hasText(Group) and hasClickAction())
        val heading = onNodeWithText(Group, useUnmergedTree = true)
        val prompt = onNodeWithText(Prompt, useUnmergedTree = true)
        val result = onAllNodesWithText(Result, useUnmergedTree = true)
        fun positions() = heading.fetchSemanticsNode().boundsInRoot.top to prompt.fetchSemanticsNode().boundsInRoot.top
        if (scrolled) runOnIdle { list.requestScrollToItem(0, initialOffset) }
        runOnIdle {
            assertTrue(list.canScrollForward, "The fixture must contain more history")
            assertEquals(scrolled, list.canScrollBackward, "The fixture must start at the intended reading position")
            assertEquals(0, list.firstVisibleItemIndex, "The live reply must be the first visible item")
            if (scrolled) assertEquals(initialOffset, list.firstVisibleItemScrollOffset)
        }

        fun toggle(shouldOpen: Boolean, frame: Int? = null) {
            val row = control.fetchSemanticsNode().boundsInRoot
            val title = heading.fetchSemanticsNode().boundsInRoot
            val clickAt = if (frame == null) row.center else Offset(title.center.x, row.center.y)
            scene.performMouseInput {
                moveTo(clickAt, delayMillis = 0)
                if (frame == null) {
                    click(clickAt)
                } else {
                    press()
                    release()
                }
            }
            runOnIdle {
                assertEquals(
                    shouldOpen, open.value, "The group should toggle at frame $frame, pointer $clickAt, row $row",
                )
            }
        }

        fun toggleAndObserve(shouldOpen: Boolean) {
            val initialPositions = positions()
            toggle(shouldOpen)
            val samples = List(32) { frame ->
                if (frame > 0) mainClock.advanceTimeByFrame()
                positions()
            }
            assertTrue(
                samples.all { it == initialPositions },
                "Group and previous prompt positions while ${if (shouldOpen) "opening" else "closing"}: $samples",
            )
        }

        val axisInset = HbAuroraLayout.DesktopWorkContentInset -
            (HbAuroraLayout.DesktopWorkAxis - HbAuroraLayout.Space)
        fun sample(pixels: PixelMap = scene.captureToImage().toPixelMap()): HandoffFrame {
            val title = heading.fetchSemanticsNode().boundsInRoot
            val previous = prompt.fetchSemanticsNode().boundsInRoot.topLeft.inPixels()
            val bounds = result.fetchSemanticsNodes().singleOrNull()?.boundsInRoot ?: Rect.Zero
            val titleInk = pixels.inkIn(title)
            val titleY = title.top.roundToInt()
            val titleCenter = title.center.y.roundToInt()
            val scanX = title.left.roundToInt() + 8
            val outline = HbAuroraColors.MessageOutline
            val bubble = IntOffset(
                (0 until scanX).first { pixels[it, titleCenter] == outline },
                (previous.y until titleCenter).first { pixels[scanX, it] == outline },
            )
            if (bounds.isEmpty) {
                return HandoffFrame(bubble, previous, titleY, titleInk, resultY = null, resultInk = 0, axisGap = 0)
            }
            // The result starts at the text inset, while the connector starts at the stage axis.
            val axis = (bounds.left - axisInset.value * Scale).roundToInt()
            val longestGap = pixels.longestAxisGap(axis, titleCenter, bounds.bottom.roundToInt())
            return HandoffFrame(
                bubble, previous, titleY, titleInk, bounds.top.roundToInt(), pixels.inkIn(bounds), longestGap,
            )
        }

        mainClock.autoAdvance = false
        try {
            if (checkToolMarkers) {
                val observed = if (incomingToolBurst) commands + newCommands else commands
                val tools = observed.map { onAllNodesWithText(it, substring = true, useUnmergedTree = true) }
                fun visibleTools(pixels: PixelMap = scene.captureToImage().toPixelMap()): List<ToolPixels> {
                    val groupBounds = heading.fetchSemanticsNode().boundsInRoot
                    val axis = (groupBounds.left - axisInset.value * Scale).roundToInt()
                    return tools.map { nodes ->
                        val bounds = nodes.fetchSemanticsNodes().map { it.boundsInRoot }
                            .filterNot { it.isEmpty }.minByOrNull { it.top } ?: Rect.Zero
                        val center = bounds.center.y.roundToInt()
                        val marker = if (bounds.isEmpty) 0 else pixels.markerInk(axis, center)
                        val axisGap = if (!incomingToolBurst || bounds.isEmpty) 0 else {
                            pixels.longestAxisGap(axis, groupBounds.center.y.roundToInt(), center)
                        }
                        ToolPixels(pixels.inkIn(bounds), marker, axisGap)
                    }
                }
                val b1 = active.events.single().copy(status = StepStatus.Done)
                val b2 = console("b2", newCommands[1], "").copy(status = StepStatus.Current)
                fun updateEngine(events: List<WorkEvent>) = runOnIdle {
                    reply.value = reply.value.copy(steps = listOf(stage, active.copy(events = events)))
                }
                val beforeAutomatic = if (scrolled) sample() else null
                updateEngine(active.events)
                val automatic = buildList {
                    repeat(8) { frame ->
                        if (scrolled && frame == 4) updateEngine(listOf(b1, b2))
                        mainClock.advanceTimeByFrame()
                        if (scrolled) add(sample())
                    }
                }
                if (beforeAutomatic != null) {
                    assertTrue(
                        automatic.all { it.bubble == beforeAutomatic.bubble && it.prompt == beforeAutomatic.prompt },
                        "Reading position shifted before any click from $beforeAutomatic: $automatic",
                    )
                }
                val frames = if (incomingToolBurst) {
                    val b3 = console("b3", newCommands[2], "").copy(status = StepStatus.Current)
                    val updates = listOf(
                        listOf(b1, b2),
                        listOf(b1, b2.copy(status = StepStatus.Failed)),
                        listOf(b1, b2.copy(status = StepStatus.Failed), b3),
                        listOf(b1, b2.copy(status = StepStatus.Failed), b3.copy(status = StepStatus.Done)),
                    )
                    val before = sample()
                    val anchors = mutableListOf<HandoffFrame>()
                    val checks = buildList {
                        updates.forEachIndexed { i, events ->
                            val frame = 8 + i * 4
                            if (i < 3) toggle(shouldOpen = i != 1, frame = frame)
                            updateEngine(events)
                            repeat(if (i == updates.lastIndex) 28 else 4) {
                                mainClock.advanceTimeByFrame()
                                val pixels = scene.captureToImage().toPixelMap()
                                anchors.add(sample(pixels))
                                add(visibleTools(pixels))
                            }
                        }
                    }
                    assertTrue(
                        anchors.all { it.bubble == before.bubble && it.prompt == before.prompt },
                        "Anchor moved after a click or engine update from $before: $anchors",
                    )
                    checks
                } else {
                    toggle(shouldOpen = true, frame = 8)
                    val early = List(28) {
                        mainClock.advanceTimeByFrame()
                        visibleTools()
                    }
                    toggle(shouldOpen = false, frame = 36)
                    repeat(28) { mainClock.advanceTimeByFrame() }
                    toggle(shouldOpen = true, frame = 64)
                    early + List(28) {
                        mainClock.advanceTimeByFrame()
                        visibleTools()
                    }
                }
                val labels = frames.last().map { it.label }
                assertTrue(labels.all { it > 100 }, "Every command must eventually be visible: ${frames.last()}")
                val partiallyOpened = frames.takeLast(28).any { frame ->
                    frame.indices.count { frame[it].label >= labels[it] * .9f } in 1 until labels.size
                }
                assertTrue(partiallyOpened, "The sampled frames must include a partially opened stage")
                val missing = frames.flatMapIndexed { frame, rows ->
                    rows.mapIndexedNotNull { row, actual ->
                        if (actual.label >= labels[row] * .9f && (actual.marker < 5 || actual.axisGap > 2)) {
                            Triple(frame, observed[row], actual)
                        } else null
                    }
                }
                assertTrue(missing.isEmpty(), "Visible tools missing an axis or marker (frame, command): $missing")
                val output = "Проверочный вывод A"
                onNodeWithText(output + "2", substring = true, useUnmergedTree = true).assertExists()
                if (incomingToolBurst) {
                    onNodeWithText(output + "1", substring = true, useUnmergedTree = true).assertExists()
                }
            } else if (duringHandoff) {
                onNodeWithText(FirstOutput, substring = true, useUnmergedTree = true).assertExists()
                onNodeWithText(SecondOutput, substring = true, useUnmergedTree = true).assertExists()
                runOnIdle { reply.value = reply.value.copy(steps = listOf(stage, active)) }
                val handoff = List(8) {
                    mainClock.advanceTimeByFrame()
                    sample()
                }
                val beforeClick = handoff.last()
                var largestResultSnap = 0
                val reversals = mutableListOf<List<Int>>()
                val manual = buildList {
                    for ((expanded, count) in listOf(true to 4, false to 4, true to 28)) {
                        val beforeToggle = sample().visibleResultY
                        toggle(shouldOpen = expanded, frame = handoff.size + size)
                        val transition = List(count + 1) { i ->
                            if (i != 0) mainClock.advanceTimeByFrame()
                            sample()
                        }
                        addAll(transition.dropLast(1))
                        val afterToggle = transition.first().visibleResultY
                        if (beforeToggle != null && afterToggle != null) {
                            largestResultSnap = maxOf(largestResultSnap, abs(beforeToggle - afterToggle))
                        }
                        val positions = transition.mapNotNull { it.visibleResultY }
                        if (positions.zipWithNext().any { (a, b) -> if (expanded) b < a - 2 else b > a + 2 }) {
                            reversals += positions
                        }
                    }
                    add(sample())
                }
                assertTrue(
                    manual.all { it.bubble == beforeClick.bubble && it.prompt == beforeClick.prompt },
                    "Anchor moved from $beforeClick during rapid disclosure: $manual",
                )
                assertTrue(manual.all { it.titleInk > 40 }, "The visible heading disappeared: $manual")
                assertTrue(
                    (listOf(beforeClick) + manual).zipWithNext().all { (a, b) -> abs(a.titleY - b.titleY) <= 2 },
                    "Heading jumped during rapid disclosure: $manual",
                )
                val visible = (handoff + manual).dropWhile { it.resultInk == 0 }
                assertTrue(visible.isNotEmpty(), "The interim result never appeared")
                assertTrue(visible.all { it.resultInk > 0 && it.axisGap <= 2 }, "Result or axis disappeared: $visible")
                assertEquals(0, largestResultSnap, "The result should keep its position on the frame of the click")
                assertTrue(reversals.isEmpty(), "The result reversed without a toggle: $reversals")
                onNodeWithText(FirstOutput, substring = true, useUnmergedTree = true).assertExists()
                onNodeWithText(SecondOutput, substring = true, useUnmergedTree = true).assertExists()
            } else {
                toggleAndObserve(shouldOpen = true)
                onNodeWithText(FirstTool, useUnmergedTree = true).assertExists()
                toggleAndObserve(shouldOpen = false)
                onNodeWithText(FirstTool, useUnmergedTree = true).assertDoesNotExist()
            }
        } finally {
            mainClock.autoAdvance = true
        }
    }

    private fun event(id: String, title: String, status: StepStatus = StepStatus.Done) = WorkEvent(
        id, title, "Вывод", List(7) { "Строка проверочного вывода." }.joinToString("\n"),
        WorkEventKind.Check, status, detailsFormat = DetailFormat.Plain,
    )

    private fun console(id: String, command: String, output: String) = WorkEvent(
        id, command, "Вывод", output, WorkEventKind.Check, StepStatus.Done,
        operation = ToolOperation.EXECUTE, command = command,
    )

    private fun Offset.inPixels() = IntOffset(x.roundToInt(), y.roundToInt())

    private fun PixelMap.inkIn(bounds: Rect): Int =
        (bounds.top.roundToInt() until bounds.bottom.roundToInt()).sumOf { y ->
            (bounds.left.roundToInt() until bounds.right.roundToInt()).count { x ->
                val pixel = this[x, y]
                pixel.alpha > .9f && pixel.red < .7f && pixel.green < .7f
            }
        }

    private fun PixelMap.markerInk(axis: Int, center: Int): Int =
        (maxOf(0, center - 10)..minOf(height - 1, center + 10)).sumOf { y ->
            (axis - 8..axis + 8).count { x ->
                val pixel = this[x, y]
                abs(x - axis) > 2 && pixel.alpha > .9f && minOf(pixel.red, pixel.green, pixel.blue) < .74f
            }
        }

    private fun PixelMap.longestAxisGap(axis: Int, start: Int, end: Int): Int {
        var gap = 0
        var longestGap = 0
        for (y in start until end) {
            val white = (axis - 1..axis).all { this[it, y] == HbAuroraColors.AgentMessage }
            gap = if (white) gap + 1 else 0
            longestGap = maxOf(longestGap, gap)
        }
        return longestGap
    }

    private data class ToolPixels(val label: Int, val marker: Int, val axisGap: Int)

    private data class HandoffFrame(
        val bubble: IntOffset,
        val prompt: IntOffset,
        val titleY: Int,
        val titleInk: Int,
        val resultY: Int?,
        val resultInk: Int,
        val axisGap: Int,
    ) {
        val visibleResultY: Int? get() = resultY.takeIf { resultInk > 0 }
    }

    private companion object {
        const val Scale = 2f
        const val Scene = "manual stage probe"
        const val Group = "Работа в терминале"
        const val FirstTool = "Проверочный инструмент один"
        const val Prompt = "Сверь контрольную результативность."
        const val Result = "Промежуточная проверка завершена."
        const val FirstOutput = "Данные первого вызова"
        const val SecondOutput = "Данные второго вызова"
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Choice
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Selection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import ru.aequicor.uikit.theme.Aurora

@OptIn(ExperimentalTestApi::class)
internal class AuroraLongToolMarkerCaptureTest {
    @Test
    @Suppress("CyclomaticComplexMethod", "LongMethod") // One visual sequence; splitting hides the frame contract.
    fun capturesToolBurstWhileUpperSearchIsRapidlyToggled() = runDesktopComposeUiTest(1440, 1440) {
        val wallpaper = runBlocking { loadAuroraBackdrop() }
        val chat = Chat("fixture", "Проверка сборки", "Heartbeat", configuration = Selection(
            Choice("codex", "ChatGPT / Codex"), Choice("sol", "6.2 Sol"), Choice("medium", "Medium"),
        ))
        val prompt = "Проверь зависимости и ход сборки Desktop."
        val groupTitle = "Исходный поиск"
        val firstTool = "Поиск зависимостей"
        val first = WorkEvent(
            "search", firstTool, firstTool,
            "Найдены настройки зависимостей.\nПроверены версии в каталоге.",
            WorkEventKind.Search, StepStatus.Done, operation = ToolOperation.SEARCH,
        )
        fun command(index: Int, status: StepStatus = StepStatus.Done) = WorkEvent(
            "run-$index", "Проверка модуля %02d".format(Locale.ROOT, index), "Вывод", "Модуль проверен.",
            WorkEventKind.Check, status, operation = ToolOperation.EXECUTE,
        )
        val upper = Step("upper", groupTitle, "", StepStatus.Done, listOf(first, command(0)))
        val completed = (1..3).map { index ->
            Step("done-$index", "Проверена конфигурация $index", "", StepStatus.Done, listOf(command(index)))
        }
        val streamText = ("Сверяю зависимости модулей, конфигурацию JVM и настройки локального запуска. " +
            "После проверки сохраню вывод и перейду к следующему модулю. ").repeat(32)
        fun working(count: Int, textLength: Int): Reply {
            val text = streamText.take(textLength)
            val thought = WorkEvent("thinking", "Размышления", text, text, WorkEventKind.Thinking,
                StepStatus.Current, detailsFormat = DetailFormat.Markdown)
            val active = Step("active", "Проверка модулей", "", StepStatus.Current,
                listOf(thought) + (4 until 4 + count).map {
                    command(it, if (it == 3 + count) StepStatus.Current else StepStatus.Done)
                }, activeTitle = "Проверяю модули Desktop")
            return Reply("work", "", steps = listOf(upper) + completed + active, promptId = "active-prompt")
        }
        val messages = listOf(
            User("active-prompt", "14:10", prompt),
            Reply("intro", "14:09", text = "Сначала сверю настройки проекта.", status = ReplyStatus.Completed),
            User("old", "14:08", "Что понадобится для запуска?"),
        ) + (1..22).map { User("older-$it", "14:00", "Предыдущая запись $it") }
        val data = mutableStateOf(AiStudioScreenState(
            loading = false, chat = chat, messages = messages, live = working(1, 52),
            activity = AiStudioScreenState.Activity.Running, expandedSteps = setOf("work/upper"),
        ))
        val draft = MutableStateFlow(Draft(chat.id))
        val engine = MutableStateFlow(LiveText("work"))
        var clicks = 0
        var markerColors = listOf<Color>()
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                HbTheme(
                    appearance = HbAppearance.Light,
                    fontFamily = HbAuroraFont(),
                    motion = HbMotionPreference.Full,
                ) {
                    markerColors = listOf(Aurora.colors.chatToolMarker, Aurora.colors.primary, Aurora.colors.danger)
                    HbDesktopFocusIndication(Modifier.fillMaxSize().testTag("chat")) {
                        AuroraWorkspace(data.value, draft, engine, wallpaper, false, { action ->
                            if (action is AiStudioAction.SetWorkExpanded && action.eventId == "search") {
                                val state = data.value
                                val key = "work/upper/search"
                                data.value = state.copy(
                                    expandedEvents = if (action.expanded) state.expandedEvents + key
                                    else state.expandedEvents - key,
                                )
                                clicks++
                            }
                        }, false, Modifier.fillMaxSize())
                    }
                }
            }
        }
        val chatView = onNodeWithTag("chat")
        val heading = onNodeWithText(groupTitle, useUnmergedTree = true)
        val promptNode = onNodeWithText(prompt, useUnmergedTree = true)
        val search = onNode(hasText(firstTool, substring = true) and hasClickAction())
        val watched = (4..19).associateWith {
            onAllNodesWithText(
                "Проверка модуля %02d".format(Locale.ROOT, it),
                substring = true,
                useUnmergedTree = true,
            )
        }
        fun anchors() = CanvasAnchor(
            heading.fetchSemanticsNode().boundsInRoot.top,
            promptNode.fetchSemanticsNode().boundsInRoot.top,
        )
        fun ImageBitmap.save(name: String) {
            Image.makeFromBitmap(asSkiaBitmap()).use { image ->
                image.encodeToData()!!.use { result ->
                    val directory = File("/private/tmp/hb-tool-marker").apply { mkdirs() }
                    File(directory, "$name.png").writeBytes(result.bytes)
                }
            }
        }
        val samples = mutableSetOf<Int>()
        var hasStableAnchor = 0
        fun capture(expected: CanvasAnchor, name: String? = null) {
            val actual = anchors()
            if (abs(expected.prompt - actual.prompt) > 1 || abs(expected.search - actual.search) > 1) {
                chatView.captureToImage().save("long-anchor-drift")
            }
            assertTrue(
                abs(expected.prompt - actual.prompt) <= 1 && abs(expected.search - actual.search) <= 1,
                "The prompt or search group moved: $expected to $actual",
            )
            hasStableAnchor++
            val bitmap = chatView.captureToImage()
            if (name != null) bitmap.save(name)
            val pixels = bitmap.toPixelMap()
            for ((index, node) in watched) {
                val bounds = node.fetchSemanticsNodes().firstOrNull { it.boundsInRoot.height >= 34f }?.boundsInRoot
                if (bounds != null) {
                    val labelInk = (bounds.top.toInt() until bounds.bottom.toInt()).sumOf { y ->
                        (bounds.left.toInt() until minOf(bounds.right.toInt(), bounds.left.toInt() + 280)).count { x ->
                            val color = pixels[x, y]
                            color.alpha > .9f && color.red < .36f && color.green < .4f && color.blue < .43f
                        }
                    }
                    if (labelInk >= 240) {
                        val toolBounds = onNodeWithTag("tool-run-$index", useUnmergedTree = true)
                            .fetchSemanticsNode().boundsInRoot
                        val axis = (toolBounds.left + 5f * 2f).roundToInt()
                        val center = toolBounds.center.y.roundToInt()
                        val marked = (maxOf(0, center - 11)..minOf(pixels.height - 1, center + 11)).any { y ->
                            (axis - 9..axis + 9).any { x ->
                                val pixel = pixels[x, y]
                                markerColors.any { (r, g, b) ->
                                    abs(pixel.red - r) + abs(pixel.green - g) + abs(pixel.blue - b) < .13f
                                }
                            }
                        }
                        assertTrue(marked, "Visible command $index has no marker at ($axis,$center)")
                        samples += index
                    }
                }
            }
        }
        mainClock.advanceTimeBy(850)
        val atStart = anchors()
        chatView.captureToImage().save("long-before")
        repeat(16) { batch ->
            if (batch in 0..7 || batch in 10..13) {
                val clickAt = search.fetchSemanticsNode().boundsInRoot.center
                chatView.performMouseInput {
                    moveTo(clickAt, delayMillis = 0)
                    press()
                    release()
                }
            }
            repeat(5) { update ->
                runOnIdle {
                    data.value = data.value.copy(live = working(batch + 2, 65 + (batch * 5 + update) * 43))
                }
                mainClock.advanceTimeByFrame()
                if (update == 4 && batch in setOf(1, 3, 6, 9)) {
                    val name = if (batch in setOf(3, 6)) "long-during-$batch" else null
                    capture(atStart, name)
                }
            }
        }
        mainClock.advanceTimeBy(700)
        capture(atStart, "long-after")
        runOnIdle {
            assertEquals(12, clicks)
            assertEquals(18, data.value.live!!.steps.last().events.size)
            assertTrue(data.value.live!!.steps.last().events.first().summary.length > 3000)
        }
        assertTrue(samples.isNotEmpty(), "The viewport never showed newly arriving commands")
        File("/private/tmp/hb-tool-marker/long-report.txt").writeText(
            "Anchored samples: $hasStableAnchor\nVerified painted markers: $samples\n",
        )
    }
}

private data class CanvasAnchor(val prompt: Float, val search: Float)

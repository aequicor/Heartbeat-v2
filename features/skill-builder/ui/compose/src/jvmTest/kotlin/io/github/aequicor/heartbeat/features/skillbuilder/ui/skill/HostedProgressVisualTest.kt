package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbPalette
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image
import ru.aequicor.uikit.theme.Aurora
import ru.aequicor.uikit.theme.AuroraPalette
import ru.aequicor.uikit.tokens.auroraMonochromeDarkColors
import ru.aequicor.uikit.tokens.auroraMonochromeLightColors
import ru.aequicor.uikit.workspace.AuthoringLayout
import ru.aequicor.uikit.workspace.WorkspaceColors

@OptIn(ExperimentalTestApi::class)
internal class HostedProgressVisualTest {
    private val question = "Напиши спецификацию к dropdown компоненту"
    private val input = Experiment("project", prompt = question, engine = "test")
    private val execution = listOf(
        Activity("start", "Исполнение", "message", "Изучу правила спецификаций и существующий dropdown в каталоге."),
        Activity("read", "Исполнение", "tool", "Прочитал SKILL.md", files = listOf("SKILL.md")),
        Activity("command", "Исполнение", "tool", "Запустил проверку", "$ python3 scripts/catalog.py list"),
        Activity("thought", "Исполнение", "reasoning", "Проверяю сигнатуры", status = "running"),
    )

    private fun live() = SkillState(
        projects = listOf(SkillState.Project("project", "Проект", "/example")),
        current = input, experiments = listOf(input), step = SkillState.Step.Queue,
        run = ExecutionSnapshot(input, "hash", usesOriginalPrompt = true),
        busy = "Исходное окружение · Повтор 1", runningStage = SkillState.Stage.Execution,
        activeEnvironment = "baseline", activeRepeat = 1, phase = SkillState.Phase.Execute,
        activity = execution,
    )

    @Test
    fun openingTheLogKeepsTheWizardPaletteAndOneLiveReply() = runDesktopComposeUiTest(1384, 826) {
        val dispatchers = testSkillDispatchers()
        var mode by mutableStateOf(HbAppearance.Light)
        val state = live()
        setContent {
            HbTheme(mode) {
                ComposeWindowOverlayHost { SkillScreen(state, dispatchers) {} }
            }
        }

        fun capture(name: String) {
            val output = System.getenv("HEARTBEAT_SKILL_CHAT_CAPTURE_DIR") ?: return
            val file = File(output, "$name.png")
            file.parentFile.mkdirs()
            Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { file.writeBytes(it.bytes) }
            }
        }

        capture("screen")
        onNodeWithContentDescription("Журнал").performClick()
        onNodeWithText("Исполнение задачи").assertExists()
        onNodeWithText(question).assertExists()
        val chat = onNodeWithTag("agent-chat", useUnmergedTree = true)
        fun backdrop() = chat.captureToImage().toPixelMap().let { it[3, it.height / 2] }
        capture("live")
        val day = backdrop()
        runOnIdle { mode = HbAppearance.Dark }
        waitForIdle()
        capture("dark")
        val night = backdrop()
        runOnIdle { mode = HbAppearance.Light }
        waitForIdle()
        onNodeWithText("Оценка").performClick()
        capture("assessment")
        onNodeWithText(question).assertDoesNotExist()
        onNodeWithText("Исполнение").performClick()
        onNodeWithText(question).assertExists()
        assertEquals(auroraMonochromeLightColors().chatBackdrop, day)
        assertEquals(auroraMonochromeDarkColors().chatBackdrop, night)
        onNodeWithTag("work-progress", useUnmergedTree = true).assertExists()
        // As in Studio, the current stage stays visible while its calls
        // open independently. Only completed stages can be collapsed.
        onNodeWithTag("step-Исполнение-read", useUnmergedTree = true).assertHasNoClickAction()
        val read = onNodeWithTag("tool-read")
        val top = read.fetchSemanticsNode().boundsInRoot.top
        read.performClick()
        mainClock.advanceTimeBy(500)
        onNodeWithTag("tool-output-read").assertExists()
        onNodeWithTag("tool-command").assertExists()
        onNodeWithTag("tool-thought").assertExists()
        assertEquals(top, read.fetchSemanticsNode().boundsInRoot.top)
        capture("details")
        read.performClick()
        onNodeWithTag("tool-output-read").assertDoesNotExist()
    }

    @Test
    fun completedRepeatKeepsOneAnswerAndOpensTheSameWorkOnHover() = runDesktopComposeUiTest(780, 700) {
        var feed by mutableStateOf(live().repeatFeed("baseline", 1))
        setContent {
            HbTheme(HbAppearance.Light) {
                HbPalette(AuroraPalette.Monochrome) {
                    HostedProgressTimeline(feed, {}, WorkStage.Execution, Modifier.fillMaxSize())
                }
            }
        }
        onNodeWithTag("tool-command").assertExists()
        val completed = execution.map { it.copy(status = "done") } +
            Activity("final", "Исполнение", "message", "Спецификация готова")
        val saved = ExecutionResult("saved", "baseline", 1, response = "Спецификация готова",
            restored = true, activity = completed)
        runOnIdle { feed = feed.copy(live = false, result = saved, events = completed, status = "") }
        mainClock.advanceTimeBy(900)
        onNodeWithText("Спецификация готова").assertExists()
        onNodeWithTag("tool-command").assertDoesNotExist()
        onNodeWithTag("message-progress").performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(650)
        val toggle = onNodeWithTag("toggle-work-progress")
        val top = toggle.fetchSemanticsNode().boundsInRoot.top
        toggle.performClick()
        mainClock.advanceTimeBy(500)
        val step = onNodeWithTag("step-Исполнение-read")
        val calls = listOf("read", "command", "thought").map { onNodeWithTag("tool-$it") }
        step.performClick()
        calls.forEach { it.assertExists() }
        step.performClick()
        calls.forEach { it.assertDoesNotExist() }
        assertEquals(top, toggle.fetchSemanticsNode().boundsInRoot.top)
        toggle.performClick()
        onNodeWithText("Спецификация готова").assertExists()
    }

    @Test
    fun monochromeIsLocalAndPreservesErrorsAndDiffColors() {
        for (mode in listOf(HbAppearance.Light, HbAppearance.Dark)) runDesktopComposeUiTest(640, 480) {
            var outside = Color.Unspecified
            var inside = listOf<Color>()
            setContent {
                HbTheme(mode, textScale = 1.2f) {
                    val parent = Aurora.colors.primary
                    HbPalette(AuroraPalette.Monochrome) {
                        val colors = WorkspaceColors.current
                        val controls = AuthoringLayout.current
                        val neutral = listOf(controls.Action, controls.Canvas, controls.HeaderExecution,
                            Aurora.colors.chatComposer, Aurora.colors.chatBackdrop)
                        val semantic = listOf(colors.Error, colors.DiffAddedInk, colors.DiffDeletedInk,
                            colors.DiffAddedSurface, colors.DiffDeletedSurface)
                        val scale = HbTheme.textScale
                        SideEffect {
                            assertEquals(1.2f, scale)
                            assertTrue(neutral.all { it.red == it.green && it.green == it.blue })
                            inside = semantic
                        }
                    }
                    val after = Aurora.colors.primary
                    SideEffect {
                        outside = after
                        assertEquals(parent, after)
                    }
                }
            }
            runOnIdle {
                assertTrue(outside.green > outside.red)
                assertTrue(inside.all { it.red != it.green })
                assertTrue(inside[0].red > inside[0].green)
                assertTrue(inside[1].green > inside[1].red)
                assertTrue(inside[2].red > inside[2].green)
            }
        }
    }
}

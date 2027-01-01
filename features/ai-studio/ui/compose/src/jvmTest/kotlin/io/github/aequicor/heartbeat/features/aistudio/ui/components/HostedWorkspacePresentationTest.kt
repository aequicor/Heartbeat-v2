package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Choice
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Selection
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
internal class HostedWorkspacePresentationTest {
    @Test
    fun workAndDraftRemainAccessibleAcrossWidthsAndAppearanceChanges() {
        for (width in listOf(320, 1280)) exercise(width)
    }

    private fun exercise(width: Int) = runDesktopComposeUiTest(width, 860) {
        val chat = conversation()
        val draft = MutableStateFlow(Screen.Draft(chatId = "work"))
        val live = MutableStateFlow(Screen.LiveText())
        val actions = mutableListOf<AiStudioAction>()
        var mode by mutableStateOf(HbAppearance.Light)
        setContent {
            HbTheme(appearance = mode, fontFamily = HbAuroraFont()) {
                AuroraWorkspace(
                    chat, draft, live, backdrop = null, touch = false, onAction = { actions += it },
                    showNavigation = true, modifier = Modifier.fillMaxSize(),
                )
            }
        }
        val editor = onNodeWithTag("chat-input")
        val send = onNodeWithTag("chat-send")
        editor.performTextInput("Покажи изменения в файлах")
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            runOnIdle { mode = appearance }
            mainClock.advanceTimeBy(800)
            waitForIdle()
            onNodeWithTag("agent-chat").assertIsDisplayed()
            onNodeWithTag("message-answer").assertIsDisplayed()
            editor.assertIsDisplayed().assertTextContains("Покажи изменения в файлах")
            send.assertIsDisplayed().assertIsEnabled()
            val area = editor.fetchSemanticsNode().boundsInRoot
            val button = send.fetchSemanticsNode().boundsInRoot
            check(area.right <= button.left && area.left >= 0 && button.right <= width)
            val folder = File("build/reports/aurora/studio").apply { mkdirs() }
            Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { png ->
                    folder.resolve("active-$width-$appearance.png").writeBytes(png.bytes)
                }
            }
        }
        send.performClick()
        waitForIdle()
        val sends = actions.filterIsInstance<AiStudioAction.SendChatDraft>()
        assertEquals(listOf(AiStudioAction.SendChatDraft("work")), sends)
    }

    private fun conversation(): Screen {
        val configuration = Selection(
            Choice("local", "AI Studio"), Choice("aurora", "Aurora"), Choice("mid", "Обычный"),
        )
        val first = Screen.WorkEvent(
            "read", "Открыть отчёт сборки", "Открыт отчёт сборки", "Все модули доступны.",
            Screen.WorkEventKind.File, Screen.StepStatus.Done, operation = Screen.ToolOperation.READ,
        )
        val test = Screen.WorkEvent(
            "tests", "Проверить модули", "Проверены модули", "BUILD SUCCESSFUL",
            Screen.WorkEventKind.Check, Screen.StepStatus.Done,
            operation = Screen.ToolOperation.EXECUTE, command = "./gradlew check",
        )
        val step = Screen.Step("release", "Проверка проекта", "", Screen.StepStatus.Done, listOf(first, test))
        val message = Screen.Reply(
            id = "answer", time = "10:25", steps = listOf(step),
            text = "**Сборка завершена.** Все проверки прошли. Можно переходить к выпуску.",
            status = Screen.ReplyStatus.Completed,
        )
        return Screen(
            loading = false,
            chat = Screen.Chat("work", "Подготовка релиза", "Aurora", configuration = configuration),
            messages = listOf(message, Screen.User("prompt", "10:24", "Проверь проект перед выпуском.")),
            expandedWork = setOf("answer"),
            expandedSteps = setOf("answer/release"),
            expandedEvents = setOf("answer/release/tests"),
        )
    }
}

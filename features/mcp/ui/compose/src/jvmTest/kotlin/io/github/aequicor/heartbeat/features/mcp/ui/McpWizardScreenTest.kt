package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmation
import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmations
import io.github.aequicor.heartbeat.features.mcp.component.McpWizardComponent
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction as Action
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState as State
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
internal class McpWizardScreenTest {

    private val wide = 1280
    private val compact = 320
    private val height = 860
    private val largeText = 1.3f
    private val server = "Каталог образцов"
    private val address = "https://catalog.example/mcp"
    private val themes = listOf(HbAppearance.Light, HbAppearance.Dark)

    @Test
    fun newConnectionKeepsDraftAndShowsValidationAcrossWidthAndThemeChanges() =
        runDesktopComposeUiTest(wide, height) {
            val initial = State(loading = false)
            val wizard = Wizard(initial)
            var width by mutableIntStateOf(wide)
            var appearance by mutableStateOf(HbAppearance.Light)
            var scale by mutableFloatStateOf(1f)
            setContent {
                HbTheme(appearance = appearance, fontFamily = HbAuroraFont(), textScale = scale) {
                    Box(Modifier.width(width.dp).fillMaxHeight().testTag("wizard")) { McpWizardScreen(wizard) }
                }
            }
            val panel = onNodeWithTag("wizard")
            onNodeWithText("Нет подключений").assertIsDisplayed()
            panel.record("empty")
            onNodeWithText("+ Подключить MCP").performClick()
            val editor = State.Editor(id = "draft")
            runOnIdle { wizard.accept(Action.New, initial.copy(editor = editor)) }
            val name = onNodeWithContentDescription("Название")
            name.performTextInput(server)
            val draft = editor.copy(name = server)
            runOnIdle { wizard.accept(Action.Name(server), initial.copy(editor = draft)) }
            onNodeWithText("Локально в песочнице").assertIsNotEnabled()
            onNodeWithText("Проверить подключение").performClick()
            val message = "Введите название и адрес сервера"
            runOnIdle { wizard.accept(Action.Verify, initial.copy(editor = draft.copy(message = message))) }
            onNodeWithText(message).performScrollTo().assertIsDisplayed()
            panel.record("validation")
            onNodeWithContentDescription("Адрес сервера").performTextInput(address)
            runOnIdle { wizard.accept(Action.Endpoint(address), initial.copy(editor = draft.copy(endpoint = address))) }
            onNodeWithText(message).assertDoesNotExist()
            for (theme in themes) {
                for (size in listOf(compact, wide)) {
                    runOnIdle {
                        width = size
                        appearance = theme
                    }
                    panel.assertWidthIsEqualTo(size.dp).record("http-$size-$theme")
                    name.assertTextContains(server)
                    onNodeWithContentDescription("Адрес сервера").assertIsDisplayed().assertTextContains(address)
                    onNodeWithText("Проверить подключение").assertIsDisplayed()
                }
            }
            runOnIdle {
                width = compact
                scale = largeText
            }
            panel.record("http-compact-large")
            onNodeWithText("Подключение").assertIsSelected()
            onNodeWithText("Доступ к проектам").assertIsDisplayed()
            onNodeWithText("Инструменты").assertIsDisplayed()
            onNodeWithContentDescription("Адрес сервера").assertTextContains(address)
            onNodeWithText("К подключениям").performClick()
            runOnIdle { wizard.accept(Action.Close, initial) }
            onNodeWithText("+ Подключить MCP").assertIsDisplayed()
        }

    @Test
    fun savedConnectionNavigatesFromSearchToProjectAndToolPermissions() = runDesktopComposeUiTest(wide, height) {
        val saved = McpConnectionSettings(
            id = "catalog", revision = 1L, name = server, transport = McpConnectionSettings.Transport.Http,
            endpoint = address, allowLocalAddresses = false, headerNames = listOf(),
            duration = McpConnectionSettings.Duration.Unlimited, expiresAtEpochMillis = null,
            accessEnabled = true, projects = listOf(),
        )
        val project = State.Project("samples", "Демонстрация")
        val initial = State(loading = false, connections = listOf(saved), projects = listOf(project))
        val wizard = Wizard(initial)
        var width by mutableIntStateOf(wide)
        setContent {
            HbTheme(appearance = HbAppearance.Dark, fontFamily = HbAuroraFont()) {
                Box(Modifier.width(width.dp).fillMaxHeight().testTag("wizard")) { McpWizardScreen(wizard) }
            }
        }
        val search = onNode(hasContentDescription("Поиск подключений") and hasSetTextAction().not())
        search.performClick()
        onNode(hasSetTextAction()).performTextInput("xyz")
        runOnIdle { wizard.accept(Action.Search("xyz"), initial.copy(search = "xyz")) }
        onNodeWithText("Ничего не найдено").assertIsDisplayed()
        onNodeWithText(server).assertDoesNotExist()
        search.performClick()
        runOnIdle { wizard.accept(Action.Search(""), initial) }
        onNodeWithText(server).performClick()
        val editor = State.Editor(saved.id, saved = saved, name = server, endpoint = address)
        runOnIdle { wizard.accept(Action.Open(saved.id), initial.copy(editor = editor)) }
        onNodeWithText("Доступ к проектам").performClick()
        val projects = editor.copy(step = State.Step.Projects)
        runOnIdle { wizard.accept(Action.SelectStep(projects.step), initial.copy(editor = projects)) }
        onNodeWithText(project.title).performClick()
        val selected = projects.copy(selectedProjects = setOf(project.id), dirty = true)
        runOnIdle { wizard.accept(Action.SetProject(project.id, true), initial.copy(editor = selected)) }
        onNodeWithText("Инструменты").performClick()
        val tool = McpConnectionSettings.ToolPermission("list_samples", "sample", McpConnectionSettings.Mode.Confirm)
        val tools = selected.copy(
            step = State.Step.Tools, toolProject = project.id, tools = mapOf(project.id to listOf(tool)),
        )
        runOnIdle { wizard.accept(Action.SelectStep(tools.step), initial.copy(editor = tools)) }
        onNodeWithTag("wizard").record("tools-wide")
        runOnIdle { width = compact }
        onNodeWithTag("wizard").record("tools-compact")
        onNodeWithText("Инструменты").assertIsSelected()
        onNodeWithText("list_samples").assertIsDisplayed()
        onNodeWithText("С подтверждением").assertIsDisplayed()
        onNodeWithText("Сохранить").performClick()
        runOnIdle { wizard.accept(Action.Save, initial) }
    }

    @Test
    fun toolConfirmationAnswersOnlyTheVisibleRequestAndDefaultsToDecline() = runDesktopComposeUiTest(wide, height) {
        val requests = Requests()
        var theme by mutableStateOf(HbAppearance.Light)
        setContent {
            HbTheme(appearance = theme, fontFamily = HbAuroraFont()) { McpToolConfirmationHost(requests) }
        }
        for (appearance in themes) {
            val id = appearance.name
            runOnIdle {
                theme = appearance
                requests.current.value = McpToolConfirmation(id, "samples", server, "list_samples", "{}")
            }
            onNodeWithText("Инструмент · list_samples").assertIsDisplayed()
            onNodeWithText("Подключение · $server").assertIsDisplayed()
            val decline = onNodeWithText("Отклонить").assertIsFocused()
            onNode(isDialog()).record("confirm-$id")
            if (appearance == HbAppearance.Light) decline.performKeyInput { pressKey(Key.Enter) }
            else onNodeWithText("Разрешить один раз").performClick()
            onNode(isDialog()).assertDoesNotExist()
        }
        assertEquals(listOf("Light" to false, "Dark" to true), requests.responses)
    }

    private fun SemanticsNodeInteraction.record(name: String) {
        val target = System.getenv("HEARTBEAT_MCP_CAPTURE_DIR")?.takeIf { it.isNotBlank() } ?: return
        val directory = File(target).apply { mkdirs() }
        Image.makeFromBitmap(captureToImage().asSkiaBitmap()).use { image ->
            checkNotNull(image.encodeToData()).use { png -> directory.resolve("$name.png").writeBytes(png.bytes) }
        }
    }

    // Supply deterministic snapshots from the owner. No transport, storage or verification is invoked.
    private class Wizard(initial: State) : McpWizardComponent {

        override val state = MutableStateFlow(initial)
        private val actions = mutableListOf<Action>()

        override suspend fun dispatch(action: Action) {
            actions += action
        }

        fun accept(expected: Action, next: State) {
            assertEquals(listOf(expected), actions)
            actions.clear()
            state.value = next
        }
    }

    private class Requests : McpToolConfirmations {

        override val current = MutableStateFlow<McpToolConfirmation?>(null)
        val responses = mutableListOf<Pair<String, Boolean>>()

        override fun respond(requestId: String, approved: Boolean) {
            responses += requestId to approved
            current.value = null
        }
    }
}

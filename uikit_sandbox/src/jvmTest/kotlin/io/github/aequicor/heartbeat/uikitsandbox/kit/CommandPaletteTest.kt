package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class CommandPaletteTest {

    private val commands = listOf(
        CommandPaletteItem("open", "Открыть", group = "Файлы"),
        CommandPaletteItem("search", "Найти", group = "Поиск"),
    )

    @Test
    fun arrowsWrapSelectionWithoutStealingFocusAndEnterRunsOnce() = runDesktopComposeUiTest(720, 520) {
        var active by mutableStateOf(0)
        val events = mutableListOf<String>()
        setContent {
            HbTheme {
                CommandPalette(
                    query = "",
                    onQueryChange = {},
                    items = commands,
                    selectedIndex = active,
                    onSelectedIndexChange = { active = it },
                    onRun = { events += it.id },
                    onDismiss = { events += "dismiss" },
                )
            }
        }

        val input = onNode(hasSetTextAction())
        input.requestFocus().performKeyInput { pressKey(Key.DirectionUp) }
        onNode(hasStateDescription("Поиск, выбрано")).assertIsSelected()
        input.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        input.performKeyInput { pressKey(Key.DirectionDown) }
        onNode(hasStateDescription("Файлы, выбрано")).assertIsSelected()
        input.assertIsFocused().performKeyInput { pressKey(Key.Escape) }
        assertEquals(listOf("search", "dismiss"), events)
    }

    @Test
    fun textClearAndClickReportTheQueryThenTheChosenCommand() = runDesktopComposeUiTest(720, 520) {
        var query by mutableStateOf("")
        val events = mutableListOf<String>()
        setContent {
            HbTheme {
                CommandPalette(
                    query = query,
                    onQueryChange = { query = it },
                    items = commands,
                    onSelectedIndexChange = { events += "select $it" },
                    onRun = { events += it.id },
                )
            }
        }

        onNode(hasSetTextAction()).performTextInput("файл")
        runOnIdle { assertEquals("файл", query) }
        onNodeWithContentDescription("Очистить поиск").performClick()
        runOnIdle { assertEquals("", query) }
        onNodeWithText("Найти").performClick()
        assertEquals(listOf("select 1", "search"), events)
    }

    @Test
    fun unavailableResultsCannotRunStaleCommandsAndEscapeStillWorks() = runDesktopComposeUiTest(720, 520) {
        var state by mutableStateOf("loading")
        val events = mutableListOf<String>()
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                CommandPalette(
                    query = "file",
                    onQueryChange = {},
                    items = if (state == "empty") emptyList() else commands,
                    loading = state == "loading",
                    errorMessage = if (state == "error") "Нет связи" else null,
                    onSelectedIndexChange = { events += "select" },
                    onRun = { events += it.id },
                    onDismiss = { events += "dismiss" },
                )
            }
        }

        val input = onNode(hasSetTextAction()).requestFocus()
        for (mode in listOf("loading", "error", "empty")) {
            runOnIdle { state = mode }
            when (mode) {
                "loading" -> onNodeWithContentDescription("Ищем команды…").assertExists()
                "error" -> onNodeWithText("Нет связи").assertIsDisplayed()
                "empty" -> onNodeWithText("Ничего не найдено").assertIsDisplayed()
            }
            onNodeWithText("Открыть").assertDoesNotExist()
            input.performKeyInput {
                pressKey(Key.DirectionDown)
                pressKey(Key.Enter)
                pressKey(Key.Escape)
            }
            runOnIdle {
                assertEquals(listOf("dismiss"), events, mode)
                events.clear()
            }
        }
    }
}

package io.github.aequicor.heartbeat.features.aienginefacade.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.AcpCheckState
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.AcpConnectionForm
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.AcpConnectionFormChange
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.EngineSettingsScreenAction as Action
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.EngineSettingsScreenState as State
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image
import ru.aequicor.uikit.workspace.EngineSettingsLayout as Layout

@OptIn(ExperimentalTestApi::class)
internal class EngineSettingsContentTest {
    @Test
    fun compactSelectionAndBackReturnToTheList() = runDesktopComposeUiTest(320, 800) {
        var state by mutableStateOf(loaded())
        val actions = mutableListOf<Action>()
        setContent {
            HbTheme(appearance = HbAppearance.Light) {
                EngineSettingsContent(state, localHost = false, onAction = { action ->
                    actions += action
                    state = when (action) {
                        is Action.Select -> state.copy(editor = connection())
                        Action.BackToList -> state.copy(editor = null)
                        else -> state
                    }
                })
            }
        }
        onNodeWithText("Рабочий движок").performClick()
        onNodeWithText("Подключение ACP").assertIsDisplayed()
        onNodeWithText("Рабочий движок").assertDoesNotExist()
        onNodeWithText("К списку").performClick()
        onNodeWithText("Рабочий движок").assertIsDisplayed()
        onNodeWithText("Подключение ACP").assertDoesNotExist()
        runOnIdle { assertEquals(listOf(Action.Select("engine-1"), Action.BackToList), actions) }
    }

    @Test
    fun connectionCheckAndUnsavedDialogDispatchTheirActions() = runDesktopComposeUiTest(320, 800) {
        var state by mutableStateOf(loaded().copy(editor = connection()))
        val actions = mutableListOf<Action>()
        setContent {
            HbTheme(appearance = HbAppearance.Light) {
                EngineSettingsContent(state, localHost = false, onAction = { action ->
                    actions += action
                    state = when (action) {
                        Action.Check -> state.copy(editor = connection().copy(check = AcpCheckState.Checking))
                        Action.BackToList -> state.copy(dialog = State.Dialog.Unsaved)
                        Action.DismissDialog -> state.copy(dialog = null)
                        else -> state
                    }
                })
            }
        }
        onNodeWithText("Проверить связь").performClick()
        onNodeWithText("Проверяем связь…").assertIsNotEnabled()
        onNodeWithText("К списку").performClick()
        onNodeWithText("Сохранить изменения?").assertIsDisplayed()
        onNodeWithText("Продолжить редактирование").performClick()
        onNodeWithText("Сохранить изменения?").assertDoesNotExist()
        onNodeWithText("Подключение ACP").assertIsDisplayed()
        runOnIdle { assertEquals(listOf(Action.Check, Action.BackToList, Action.DismissDialog), actions) }
    }

    @Test
    fun breakpointRetainsEditorAndChangesPanesInBothThemes() {
        val breakpoint = Layout.twoPaneBreakpoint.value.toInt()
        for (width in listOf(320, breakpoint - 1, breakpoint + 1)) verifyLayout(width, breakpoint)
    }

    private fun verifyLayout(width: Int, breakpoint: Int) = runDesktopComposeUiTest(width, 800) {
        var theme by mutableStateOf(HbAppearance.Light)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                HbTheme(appearance = theme) {
                    EngineSettingsContent(loaded().copy(editor = connection()), localHost = false, onAction = {})
                }
            }
        }
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            runOnIdle { theme = appearance }
            onNodeWithText("Подключение ACP").assertIsDisplayed()
            onNodeWithText("Проверить связь").assertIsDisplayed()
            onNodeWithText("Сохранить").assertIsDisplayed()
            val checkBounds = onNodeWithText("Проверить связь").fetchSemanticsNode().boundsInRoot
            assertTrue(checkBounds.left >= 0f && checkBounds.right <= width)
            val title = onNodeWithText("Подключение ACP").fetchSemanticsNode().boundsInRoot
            val settings = onNodeWithText("Настройки движка").fetchSemanticsNode().boundsInRoot
            assertTrue(settings.top >= title.bottom + 8f || settings.left >= title.right + 8f)
            if (width == 320) {
                val save = onNodeWithText("Сохранить").fetchSemanticsNode().boundsInRoot
                assertTrue(save.top >= checkBounds.bottom + 8f)
            }
            if (width < breakpoint) {
                onNodeWithText("К списку").assertIsDisplayed()
                onNodeWithText("Рабочий движок").assertDoesNotExist()
            } else {
                onNodeWithText("Рабочий движок").assertIsDisplayed()
                onNodeWithText("К списку").assertDoesNotExist()
            }
            System.getenv("HEARTBEAT_ENGINE_CAPTURE_DIR")?.takeIf { it.isNotBlank() }?.let { directory ->
                val target = File(directory).apply { mkdirs() }.resolve("engine-$width-$appearance.png")
                Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                    checkNotNull(image.encodeToData()).use { data -> target.writeBytes(data.bytes) }
                }
            }
        }
    }

    @Test
    fun narrowEnvironmentFieldsAndValidationRemainAccessible() = runDesktopComposeUiTest(320, 800) {
        val invalid = connection().copy(form = connection().form.copy(
            environment = listOf(AcpConnectionForm.Variable(4, value = "значение")),
        ))
        val actions = mutableListOf<Action>()
        setContent {
            HbTheme(appearance = HbAppearance.Dark) {
                EngineSettingsContent(loaded().copy(editor = invalid), localHost = false, onAction = { actions += it })
            }
        }
        onNodeWithText("Введите имя переменной").performScrollTo().assertIsDisplayed()
        onNodeWithText("Проверить связь").assertIsNotEnabled()
        onNodeWithText("Сохранить").assertIsNotEnabled()
        val label = onNodeWithText("Значение").fetchSemanticsNode().boundsInRoot
        val field = onNodeWithContentDescription("Значение").fetchSemanticsNode().boundsInRoot
        assertTrue(label.left >= field.left && label.right <= field.right)
        onNodeWithContentDescription("Удалить переменную").performClick()
        onNodeWithText("Добавить строку").performScrollTo().assertIsDisplayed().performClick()
        runOnIdle {
            assertEquals(listOf<Action>(Action.EditConnection(AcpConnectionFormChange.VariableRemoved(4)),
                Action.EditConnection(AcpConnectionFormChange.VariableAdded(5))), actions)
        }
    }

    private fun loaded() = State.Loaded(rows = listOf(State.Row("engine-1", "Рабочий движок", "codex-acp")))

    private fun connection() = State.Editor.Connection(
        engineId = "engine-1",
        changed = true,
        form = AcpConnectionForm(name = "Основное подключение", command = "codex-acp"),
    )
}

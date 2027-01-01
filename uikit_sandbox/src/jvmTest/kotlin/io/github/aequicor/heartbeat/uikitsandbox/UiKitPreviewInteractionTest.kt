package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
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
import io.github.aequicor.heartbeat.uikitsandbox.preview.UiKitPreviewHost
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class UiKitPreviewInteractionTest {

    private val registry = UiKitRegistryLoader.loadFromClasspath()

    @Test
    fun previewRecoversFromFailureAndClearsLocalDecisionsBetweenScenarios() = runDesktopComposeUiTest(760, 520) {
        var id by mutableStateOf("tool-call-card")
        var state by mutableStateOf("error")
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                val entry = requireNotNull(registry.entry(id))
                UiKitPreviewHost(entry, state, entry.initialParams)
            }
        }

        onNodeWithText("Повторить").performClick()
        onNodeWithText("Готово").assertIsDisplayed()
        onNodeWithText("Чтение файла").performClick()
        onNodeWithText("420 ms · 3.1 KB").assertDoesNotExist()
        runOnIdle { state = "loading" }
        onNodeWithText("Выполняется").assertIsDisplayed()
        onNodeWithText("Готово").assertDoesNotExist()
        runOnIdle {
            id = "approval-card"
            state = "default"
        }
        onNodeWithText("Отклонить").performClick()
        onNodeWithText("Запрос отклонён. Файл не изменён.").assertIsDisplayed()
        onNodeWithText("Разрешить").assertIsNotEnabled()
        runOnIdle { state = "empty" }
        onNodeWithText("Детали запроса недоступны").assertIsDisplayed()
        onNodeWithText("write_file").assertDoesNotExist()
        runOnIdle {
            id = "context-meter"
            state = "default"
        }
        onNodeWithText("Контекст запуска").performClick()
        onNodeWithText("Свободно 45 600 токенов").assertIsDisplayed()
    }

    @Test
    fun searchAndReopenAreLocalToTheCurrentPreview() = runDesktopComposeUiTest(760, 520) {
        var id by mutableStateOf("command-palette")
        setContent {
            HbTheme {
                val entry = requireNotNull(registry.entry(id))
                UiKitPreviewHost(entry, entry.defaultState, entry.initialParams)
            }
        }

        onNodeWithContentDescription("Очистить поиск").performClick()
        val input = onNode(hasSetTextAction())
        input.performTextInput("тесты")
        onNodeWithText("Прочитать файл").assertDoesNotExist()
        input.requestFocus().performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Выбрана команда «Запустить тесты». Запуск в примере отключён.").assertIsDisplayed()
        onNodeWithText("Открыть палитру").performClick()
        onNodeWithText("Запустить тесты").assertIsDisplayed()
        input.requestFocus().performKeyInput { pressKey(Key.Escape) }
        onNodeWithText("Открыть палитру").assertIsDisplayed()
        runOnIdle { id = "row-settings" }
        val toggle = onNodeWithContentDescription("Автозапуск")
        toggle.assertIsOn().performClick()
        toggle.assertIsOff()
    }
}

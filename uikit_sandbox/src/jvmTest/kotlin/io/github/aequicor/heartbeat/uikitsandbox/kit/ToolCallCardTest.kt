package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ToolCallCardTest {

    @Test
    fun expansionFollowsOwnerForKeyboardMouseAndAccessibility() = runDesktopComposeUiTest(640, 380) {
        var open by mutableStateOf(false)
        val changes = mutableListOf<Boolean>()
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                ToolCallCard(
                    title = "Файл",
                    tool = "read_file",
                    target = "app.kt",
                    selected = true,
                    details = "val result = 42",
                    expanded = open,
                    onExpandedChange = { changes += it },
                )
            }
        }

        val header = onNodeWithText("Файл")
        header.assertIsSelected().performMouseInput { click(center) }
        assertEquals(listOf(true), changes)
        onNodeWithText("val result = 42").assertDoesNotExist()
        runOnIdle { open = true }
        onNodeWithText("val result = 42").assertIsDisplayed()
        header.performSemanticsAction(SemanticsActions.Collapse)
        assertEquals(listOf(true, false), changes)
        runOnIdle { open = false }
        header.performSemanticsAction(SemanticsActions.Expand)
        runOnIdle { open = true }
        header.requestFocus().performKeyInput { pressKey(Key.Enter) }
        assertEquals(listOf(true, false, true, false), changes)
    }

    @Test
    fun failureReplacesStatusPreservesOutputAndDisablesRetryAndDisclosure() = runDesktopComposeUiTest(640, 380) {
        var enabled by mutableStateOf(true)
        val actions = mutableListOf<String>()
        setContent {
            HbTheme {
                ToolCallCard(
                    title = "Чтение",
                    tool = "read_file",
                    target = "app.kt",
                    details = "Частичный результат",
                    metadata = "426 ms",
                    errorMessage = "Доступ запрещён",
                    enabled = enabled,
                    onExpandedChange = { actions += "toggle" },
                    onRetry = { actions += "retry" },
                )
            }
        }

        onNodeWithText("Ошибка").assertIsDisplayed()
        onNodeWithText("Готово").assertDoesNotExist()
        onNodeWithText("Доступ запрещён").assertIsDisplayed()
        onNodeWithText("Частичный результат").assertIsDisplayed()
        onNodeWithText("426 ms").assertIsDisplayed()
        onNodeWithText("Повторить").performClick()
        runOnIdle { enabled = false }
        onNodeWithText("Повторить").assertDoesNotExist()
        onNodeWithText("Чтение").assertIsNotEnabled()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.Collapse))
            .performMouseInput { click(center) }
        assertEquals(listOf("retry"), actions)
    }

    @Test
    fun emptyResultWaitsForLoadingAndNeverReplacesActualOutput() = runDesktopComposeUiTest(640, 380) {
        var loading by mutableStateOf(true)
        var output by mutableStateOf<String?>(null)
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                ToolCallCard(
                    title = "Поиск",
                    tool = "grep",
                    loading = loading,
                    details = output,
                    emptyMessage = "Совпадений нет",
                )
            }
        }

        onNodeWithContentDescription("Выполняется…").assertExists()
        onNodeWithText("Совпадений нет").assertDoesNotExist()
        runOnIdle { loading = false }
        onNodeWithText("Совпадений нет").assertIsDisplayed()
        runOnIdle { output = "line 12" }
        onNodeWithText("line 12").assertIsDisplayed()
        onNodeWithText("Совпадений нет").assertDoesNotExist()
    }
}

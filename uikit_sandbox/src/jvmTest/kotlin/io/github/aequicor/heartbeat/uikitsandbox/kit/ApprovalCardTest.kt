package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ApprovalCardTest {

    @Test
    fun pendingDecisionBlocksBothActionsAndFailureAllowsRecovery() = runDesktopComposeUiTest(660, 440) {
        var sending by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        val decisions = mutableListOf<String>()
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                ApprovalCard(
                    title = "Изменить файл",
                    request = "rules.md",
                    risk = HbStatusTone.Error,
                    details = listOf("Операция" to "write_file"),
                    loading = sending,
                    errorMessage = error,
                    onApprove = {
                        decisions += "approve"
                        sending = true
                    },
                    onReject = { decisions += "reject" },
                )
            }
        }

        onNodeWithText("Высокий риск").assertIsDisplayed()
        val reject = onNodeWithText("Отклонить")
        val approve = onNodeWithText("Разрешить")
        reject.requestFocus().performKeyInput { pressKey(Key.Tab) }
        approve.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        onNode(hasStateDescription("Ожидает подтверждения")).assertExists()
        onNodeWithText("rules.md").assertIsDisplayed()
        onNodeWithText("write_file").assertIsDisplayed()
        approve.assertIsNotEnabled().performMouseInput { click(center) }
        reject.assertIsNotEnabled().performMouseInput { click(center) }
        assertEquals(listOf("approve"), decisions)
        runOnIdle {
            sending = false
            error = "Сбой отправки"
        }
        onNodeWithText("Сбой отправки").assertIsDisplayed()
        reject.performClick()
        assertEquals(listOf("approve", "reject"), decisions)
    }

    @Test
    fun absentDecisionHasNoButtonAndEscapeDoesNotApprove() = runDesktopComposeUiTest(620, 360) {
        var approved = 0
        setContent {
            HbTheme {
                ApprovalCard(
                    title = "Выполнить",
                    request = "check",
                    approveLabel = "Запустить",
                    onApprove = { approved++ },
                    emptyMessage = "Нет параметров",
                )
            }
        }

        onNodeWithText("Нет параметров").assertIsDisplayed()
        onNodeWithText("Отклонить").assertDoesNotExist()
        onNodeWithText("Запустить").requestFocus().performKeyInput { pressKey(Key.Escape) }
        assertEquals(0, approved)
    }
}

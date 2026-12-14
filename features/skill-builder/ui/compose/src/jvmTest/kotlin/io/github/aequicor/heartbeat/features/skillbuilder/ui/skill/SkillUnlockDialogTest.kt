package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SkillUnlockDialogTest {

    @Test
    fun offersRestoreAndKeepFileChoices() = runComposeUiTest {
        var restored = false
        var released = false
        var resumed = false
        val failure = ExecutionResult.Failure(
            stage = ExecutionResult.Failure.Stage.Restore,
            message = "Проект изменён вне прогона.",
        )

        setContent {
            HbTheme {
                SkillUnlockDialog(
                    failure = failure,
                    busy = false,
                    canResume = true,
                    onResume = { resumed = true },
                    onRestore = { restored = true },
                    onRelease = { released = true },
                    onClose = {},
                )
            }
        }

        onNode(hasText("Продолжить оценку") and hasClickAction()).performClick()
        onNode(hasText("Восстановить исходное состояние") and hasClickAction()).performClick()
        onNode(hasText("Оставить файлы и разблокировать") and hasClickAction()).performClick()

        assertTrue(resumed)
        assertTrue(restored)
        assertTrue(released)
    }
}

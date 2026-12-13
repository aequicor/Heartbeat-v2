package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class SkillFailureDialogTest {

    @Test
    fun showsTheReasonTechnicalDetailsAndJournal() = runComposeUiTest {
        val failure = ExecutionResult.Failure(
            stage = ExecutionResult.Failure.Stage.Operation,
            message = "Проект изменён вне прогона. Посторонние правки сохранены, запуск остановлен.",
            hint = "Проверьте сторонние правки и повторите запуск.",
            technical = "IllegalStateException: проект изменён",
        )

        setContent {
            SkillFailureDialog(
                failure = failure,
                log = listOf("Исполнение · старт"),
                retry = null,
                onAction = {},
                onClose = {},
            )
        }

        // The dialog header and the failure panel both name the stage.
        onAllNodesWithText("Ошибка · Операция").assertCountEquals(2)
        onNodeWithText(failure.message).assertIsDisplayed()
        onNodeWithText("Технические детали").assertIsDisplayed()
        onNodeWithText("Журнал").assertIsDisplayed()
        onNodeWithText("Скопировать журнал").assertIsDisplayed()
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AgentRequestQueueTest {

    @Test
    fun embeddedQuestionOpensTheFormAndSubmitsTheOriginalChoiceValue() = runDesktopComposeUiTest(1000, 800) {
        val actions = mutableListOf<SkillAction>()
        val title = "Для какой платформы нужен интерфейс?"
        val field = AgentRequest.Field(
            "0", title, required = true, multiple = false, freeText = true,
            options = mapOf("Desktop" to "Desktop — Windows и macOS", "Mobile" to "Mobile"),
        )
        val request = AgentRequest(
            "session", "question", title, mapOf("submit" to "Ответить", "decline" to "Отменить запрос"),
            fields = listOf(field),
        )
        val state = SkillState(requests = listOf(request), busy = "Исполнение")
        setContent {
            HbTheme { Box { SkillRequests(state, true, { actions += it }, {}) } }
        }
        onNodeWithText("Опросники · 1").assertIsSelected()
        onNodeWithText("Безопасность · 0").assertExists()
        onNodeWithText("Разрешить один раз").assertDoesNotExist()
        onNodeWithText(title).assertExists()
        onNodeWithText("Ответить").assertIsNotEnabled()
        onNodeWithContentDescription("Ваш ответ").performTextInput("Свой ответ")
        onNodeWithText("Desktop — Windows и macOS").performClick()
        assertTrue(actions.isEmpty())
        onNodeWithText("Ответить").performClick()
        assertEquals(SkillAction.Answer(request, "submit", mapOf("0" to listOf("Desktop"))), actions.single())
    }

    @Test
    fun commandApprovalShowsTheOneTimeChoiceAndExplainsWhenUnavailable() = runDesktopComposeUiTest(900, 720) {
        val actions = mutableListOf<SkillAction>()
        val command = AgentRequest(
            "s", "command", "Run check", mapOf("cancel" to "Отклонить"), permission = true,
            command = "git status --porcelain", approvalOffered = true, allowOnce = "proceed_once",
        )
        var live by mutableStateOf(SkillState(requests = listOf(command)))
        setContent { HbTheme { Box { SkillRequests(live, true, { actions += it }, {}) } } }
        onNodeWithText("Отклонить").assertIsEnabled()
        onNodeWithText("Разрешить один раз").assertIsEnabled().performClick()
        assertEquals(SkillAction.Answer(command, "proceed_once"), actions.single())
        runOnIdle {
            live = live.copy(requests = listOf(command.copy(id = "next", approvalOffered = false, allowOnce = null)))
        }
        onNodeWithText("Разрешить один раз").assertIsNotEnabled()
        onNodeWithText("Движок не предложил разовое разрешение.").assertExists()
        onNodeWithText("Отклонить").assertIsEnabled()
        assertEquals(1, actions.size)
    }

    @Test
    fun nextPermissionAppearsWhenTheSelectedQuestionnaireEnds() = runDesktopComposeUiTest(1000, 800) {
        val actions = mutableListOf<SkillAction>()
        val question = AgentRequest("s", "1", "Choose", mapOf("submit" to "Send"))
        val permission = AgentRequest(
            "s", "2", "Read", mapOf("no" to "Reject"), permission = true,
            readPath = "sample.txt", approvalOffered = true, allowOnce = "yes",
        )
        var live by mutableStateOf(SkillState(requests = listOf(permission, question)))
        setContent {
            HbTheme {
                Box { SkillRequests(live, visible = true, onAction = { actions += it }, onClose = {}) }
            }
        }
        onNodeWithText("Опросники · 1").performClick()
        runOnIdle { live = live.copy(requests = listOf(permission)) }
        waitForIdle()
        onNodeWithText("sample.txt").assertExists()
        assertTrue(actions.isEmpty())
        onNodeWithText("Разрешить один раз").performClick()
        assertEquals(permission, (actions.single() as SkillAction.Answer).request)
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

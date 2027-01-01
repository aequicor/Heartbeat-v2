package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.rememberHostedAgentChatState
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

@Composable
internal fun HostedSubagentHistory(agent: Subagent) {
    val links = LocalUriHandler.current
    val hosted = rememberHostedAgentChatState(ChatSnapshot(
        chatId = "subagent-${agent.id}", messages = agent.chatSubagent().history.orEmpty(),
        capabilities = skillChatCapabilities(false, false),
    )) { }
    AuroraAgentChat(hosted, { action ->
        if (action is ChatAction.OpenLink) openSkillChatLink(action.url, links)
    }, Modifier.fillMaxWidth().height(Tokens.TaskHeight), slots = ChatSlots(readOnly = true))
}

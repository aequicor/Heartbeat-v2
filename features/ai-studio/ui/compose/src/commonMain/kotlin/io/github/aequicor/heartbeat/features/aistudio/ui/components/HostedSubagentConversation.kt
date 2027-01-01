package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatCapabilities
import ru.aequicor.uikit.chat.ChatServices
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.rememberChatFileAccess
import ru.aequicor.uikit.chat.rememberHostedAgentChatState

@Composable
internal fun HostedSubagentConversation(
    conversation: Screen.SubagentConversation,
    subagentId: String,
    touch: Boolean,
    captionClearance: Dp,
    onAction: (AiStudioAction) -> Unit,
) {
    val messages = conversation.messages.orEmpty()
    val uriHandler = LocalUriHandler.current
    val mapped = remember(messages) { messages.map { it.hostedMessage(messages, Screen.LiveText()) } }
    val snapshot = ChatSnapshot(
        chatId = "subagent:$subagentId",
        messages = mapped,
        capabilities = ChatCapabilities(attachments = false, reply = false, quotes = false, edit = false),
    )
    val model = rememberHostedAgentChatState(snapshot) {}
    val platform = rememberChatFileAccess()
    val files = rememberHostedFiles(messages, listOf())
    val services = ChatServices(
        diagrams = rememberHostedDiagramRenderer(),
        files = platform.copy(
            read = rememberHostedReader(files, platform),
            open = { file ->
                val source = files.find(file.id, file.ownerMessageId)
                onAction(hostedSubagentFileAction(source, file.id))
            },
        ),
    )
    AuroraAgentChat(
        state = model,
        onAction = { if (it is ChatAction.OpenLink) uriHandler.openUri(it.url) },
        modifier = Modifier.fillMaxSize(),
        services = services,
        slots = ChatSlots(
            readOnly = true,
            tryOpenFile = { owner, file ->
                val action = hostedSubagentFileAction(files.find(file.id, owner), file.id)
                if (action is AiStudioAction.OpenAttachmentLink) {
                    onAction(action)
                    true
                } else false
            },
            top = {
                Column(Modifier.padding(top = captionClearance)) {
                    AuroraChip("К родительскому чату", { onAction(AiStudioAction.CloseSubagentConversation) },
                        touch = touch)
                    AuroraText(conversation.title)
                }
            },
            empty = {
                when {
                    conversation.loading -> AuroraText("Загрузка истории…")
                    conversation.output.isNotBlank() -> AuroraText(conversation.output)
                    else -> AuroraText("История пока пуста")
                }
            },
        ),
    )
}

/** Deferred links are resolved by the parent's existing attachment-link policy. */
internal fun hostedSubagentFileAction(source: Screen.File?, fallbackId: String): AiStudioAction {
    val target = source?.originalUri?.takeIf { source.deferredReading && it.isNotBlank() }
    return if (target != null) AiStudioAction.OpenAttachmentLink(target)
    else AiStudioAction.OpenFile(source?.openId ?: fallbackId)
}

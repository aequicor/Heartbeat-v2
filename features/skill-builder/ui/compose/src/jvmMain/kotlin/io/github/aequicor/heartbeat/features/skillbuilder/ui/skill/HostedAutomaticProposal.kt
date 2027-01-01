package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AutomaticEdit
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.UserMessage
import ru.aequicor.uikit.chat.rememberHostedAgentChatState
import ru.aequicor.uikit.theme.Aurora
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

@Composable
internal fun HostedAutomaticProposal(edit: AutomaticEdit, before: Map<String, String?>) {
    val current = edit.proposal ?: edit.parent
    val paths = edit.parent.files.keys + current.files.keys
    val previous = paths.associateWith { path -> edit.parent.files.getOrElse(path) { before[path] } }
    val files = paths.associateWith { path -> current.files.getOrElse(path) { before[path] } }
    val changes = HypothesisChanges(current.copy(files = files), previous, edit.parent.prompt,
        current.description, current.name)
    val links = LocalUriHandler.current
    val hosted = rememberHostedAgentChatState(ChatSnapshot(
        chatId = "automatic-${current.id}-${current.version}",
        messages = listOf(
            UserMessage("feedback", ChatDraft(edit.feedback)),
            AgentMessage("proposal", text = edit.proposal?.description ?: edit.parent.description),
        ),
        capabilities = skillChatCapabilities(false, false),
    )) { }
    Column(Modifier.fillMaxSize().padding(Aurora.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Aurora.spacing.small)) {
        SkillText("${current.name} · Версия ${current.version}", bold = true)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val split = maxWidth >= Tokens.ApplyMaxWidth && changes.count > 0
            @Composable fun Chat(modifier: Modifier = Modifier) {
                AuroraAgentChat(hosted, { action ->
                    if (action is ChatAction.OpenLink) openSkillChatLink(action.url, links)
                }, modifier, slots = ChatSlots(readOnly = true,
                    top = { SkillText("Замечания к версии ${edit.parent.version}", bold = true) },
                    aboveComposer = {
                        if (edit.proposal != null && changes.count == 0) SkillText("В файлах нет изменений", size = 13)
                    }))
            }
            @Composable fun Changes(modifier: Modifier = Modifier) {
                DiffList(modifier,
                    verticalArrangement = Arrangement.spacedBy(Aurora.spacing.small)) { draftDiff(changes, previous) }
            }
            if (split) Row(Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(Aurora.spacing.medium)) {
                Chat(Modifier.weight(1f))
                Changes(Modifier.weight(1f))
            } else Column(Modifier.fillMaxSize()) {
                Chat(Modifier.weight(1f))
                if (changes.count > 0) Changes(Modifier.weight(1f))
            }
        }
    }
}

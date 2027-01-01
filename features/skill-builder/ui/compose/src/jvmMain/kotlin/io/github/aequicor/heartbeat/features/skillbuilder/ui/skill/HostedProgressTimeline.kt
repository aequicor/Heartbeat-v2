package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatAttempt
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatMessage
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.ChatTurn
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.UserMessage
import ru.aequicor.uikit.chat.rememberHostedAgentChatState
import ru.aequicor.uikit.theme.Aurora

@Composable
@NonRestartableComposable
internal fun HostedProgressTimeline(
    feed: ProgressFeed,
    onRequests: () -> Unit,
    stage: WorkStage?,
    modifier: Modifier = Modifier,
) {
    HostedProgressTimeline(feed, onRequests, stage, null, modifier)
}

@Composable
internal fun HostedProgressTimeline(
    feed: ProgressFeed,
    onRequests: () -> Unit,
    stage: WorkStage?,
    onStop: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val events = feed.eventsFor(stage)
    val children = events.children().ifEmpty {
        if (!feed.stageTabs || feed.evaluating == (stage == WorkStage.Assessment)) {
            feed.subagents.map { it.chatSubagent() }
        }
        else listOf()
    }
    val id = "work-${feed.result?.id.orEmpty()}-${stage?.name.orEmpty()}"
    val messages = buildList<ChatMessage> {
        if (stage != WorkStage.Assessment && feed.task.isNotBlank()) add(UserMessage("task", ChatDraft(feed.task)))
        events.forEachIndexed { index, event ->
            val details = listOf(event.detail,
                event.files.joinToString("\n")).filter(String::isNotBlank).joinToString("\n")
            add(AgentMessage("event-${event.phase}-${event.id}-$index", text = event.title,
                steps = if (details.isBlank()) listOf() else listOf(event).steps()))
        }
        if (feed.live) add(AgentMessage("progress", status = ReplyStatus.Running))
    }
    val links = LocalUriHandler.current
    val hosted = rememberHostedAgentChatState(ChatSnapshot(
        chatId = id, messages = messages, subagents = children,
        turn = if (feed.live) ChatTurn(ChatAttempt(id, 1), null, "progress") else null,
        capabilities = skillChatCapabilities(feed.live, false),
    )) { }
    AuroraAgentChat(
        state = hosted, modifier = modifier, onAction = { action ->
            if (action is ChatAction.OpenLink) openSkillChatLink(action.url, links)
        },
        slots = ChatSlots(
            readOnly = true,
            top = { ProgressStatus(feed, onRequests, onStop) },
            aboveComposer = { Column(Modifier.fillMaxWidth().padding(Aurora.spacing.medium)) {
                ProgressOutcome(feed, stage, events)
            } },
        ),
    )
}

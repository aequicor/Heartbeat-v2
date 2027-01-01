package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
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
    val events = remember(feed.events, feed.stageTabs, stage) { feed.eventsFor(stage) }
    val snapshot = remember(feed, stage) { feed.progressTranscript(stage, events) }
    val hosted = rememberHostedAgentChatState(snapshot) { }
    val links = LocalUriHandler.current
    val active = feed.isActiveStage(stage)
    val outcome = feed.hasOutcome(stage)
    val empty = events.isEmpty() && feed.result == null && !active
    AuroraAgentChat(
        state = hosted, modifier = modifier, onAction = { action ->
            if (action is ChatAction.OpenLink) openSkillChatLink(action.url, links)
        },
        slots = ChatSlots(
            readOnly = true,
            expandedWork = snapshot.skillWorkKeys(),
            top = { if (!feed.live || active) ProgressStatus(feed, onRequests, onStop) },
            empty = { if (!outcome) ProgressPlaceholder(stage, feed.live) },
            aboveComposer = {
                if (outcome || empty && snapshot.messages.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(Aurora.spacing.medium)) {
                        ProgressOutcome(feed, stage, events)
                    }
                }
            },
        ),
    )
}

private fun ProgressFeed.hasOutcome(stage: WorkStage?): Boolean =
    failureFor(stage) != null || stage == WorkStage.Assessment && result != null

private fun ProgressFeed.isActiveStage(stage: WorkStage?): Boolean =
    live && (!stageTabs || evaluating == (stage == WorkStage.Assessment))

/** One question and one reply per session. Preserve the reply ID across streaming and finalization. */
internal fun ProgressFeed.progressTranscript(
    stage: WorkStage?,
    events: List<Activity> = eventsFor(stage),
): ChatSnapshot {
    val assessment = stage == WorkStage.Assessment
    val active = isActiveStage(stage)
    val id = "work-$conversation-${stage?.name.orEmpty()}"
    val prompt = if (assessment) events.firstOrNull { it.kind == "prompt" } else null
    val question = if (assessment) prompt?.detail.orEmpty() else task
    val user = question.takeIf(String::isNotBlank)?.let { UserMessage("task", ChatDraft(it)) }
    val answer = if (assessment) "" else result?.executorResponse.orEmpty()
    val session = if (question.isNotBlank() && prompt != null) events.filterNot { it === prompt } else events
    val reply = session.skillReply("progress", answer, replyStatus(active, stage))
    val messages = buildList<ChatMessage> {
        if (user != null) add(user)
        if (active || reply.hasContent()) add(reply)
    }
    val children = events.children().ifEmpty { stageSubagents(assessment) }
    return ChatSnapshot(
        chatId = id, messages = messages, subagents = children,
        turn = if (active) ChatTurn(ChatAttempt(id, 1), user?.id, reply.id) else null,
        capabilities = skillChatCapabilities(active, false),
    )
}

private fun AgentMessage.hasContent(): Boolean = steps.isNotEmpty() || text.isNotBlank() || !interim.isNullOrBlank()

private fun ProgressFeed.stageSubagents(assessment: Boolean) =
    if (!stageTabs || evaluating == assessment) subagents.map { it.chatSubagent() } else listOf()

internal fun ProgressFeed.failureFor(stage: WorkStage?): ExecutionResult.Failure? = failure?.takeIf {
    !stageTabs || (it.stage == ExecutionResult.Failure.Stage.Evaluate) == (stage == WorkStage.Assessment)
}

private fun ProgressFeed.replyStatus(active: Boolean, stage: WorkStage?): ReplyStatus {
    if (active) return ReplyStatus.Running
    return when (failureFor(stage)?.kind) {
        null -> ReplyStatus.Completed
        ExecutionResult.Failure.Kind.Cancelled, ExecutionResult.Failure.Kind.Interrupted -> ReplyStatus.Stopped
        ExecutionResult.Failure.Kind.Error -> ReplyStatus.Failed
    }
}

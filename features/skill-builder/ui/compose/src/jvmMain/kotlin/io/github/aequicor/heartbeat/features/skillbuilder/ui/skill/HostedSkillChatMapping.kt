package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatAttempt
import ru.aequicor.uikit.chat.ChatCapabilities
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.ChatMessage
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.ChatSubagent
import ru.aequicor.uikit.chat.ChatTurn
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolEvent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.UserMessage
import ru.aequicor.uikit.chat.WorkStatus
import ru.aequicor.uikit.chat.WorkStep

private fun Activity.workStatus(): WorkStatus = when (status.lowercase()) {
    "running", "in_progress", "started" -> WorkStatus.Running
    "failed", "error" -> WorkStatus.Failed
    "cancelled", "canceled", "stopped" -> WorkStatus.Stopped
    "waiting", "pending" -> WorkStatus.Waiting
    else -> WorkStatus.Completed
}

internal fun List<Activity>.steps(reply: String = ""): List<WorkStep> {
    val visible = filterNot { event ->
        event.kind == "message" && (event.title == reply ||
            event.phase == "Оценка" && event.title.trimStart().startsWith("{"))
    }
    val groups = mutableListOf<MutableList<Activity>>()
    visible.forEach { event ->
        if (groups.lastOrNull()?.firstOrNull()?.phase != event.phase) groups.add(mutableListOf())
        groups.last().add(event)
    }
    return groups.map { group ->
        val first = group.first()
        val status = if (group.any { it.workStatus() == WorkStatus.Running }) WorkStatus.Running
            else group.last().workStatus()
        WorkStep(
            id = "${first.phase}-${first.id}", title = first.phase.ifBlank { "Работа агента" },
            status = status, events = group.map { it.chatToolEvent() },
        )
    }
}

private fun Activity.chatToolEvent(): ToolEvent {
    val thinking = kind == "reasoning" || kind == "think"
    val detail = listOfNotNull(
        title.takeIf { thinking && it.isNotBlank() },
        detail.takeIf(String::isNotBlank),
        files.takeIf { it.isNotEmpty() }?.joinToString("\n"),
    ).joinToString("\n\n")
    val type = when {
        thinking -> ToolKind.Think
        detail.startsWith("$ ") -> ToolKind.Execute
        else -> ToolKind.fromAcp(kind.lowercase())
    }
    return ToolEvent(
        id = id, title = if (thinking) "Размышления" else title, status = workStatus(), kind = type,
        content = if (detail.isBlank()) listOf() else listOf(ToolContent.Markdown(detail)),
        subagentId = subagent?.id,
    )
}

internal fun Subagent.chatSubagent(): ChatSubagent = ChatSubagent(
    id = id, title = title,
    status = when (activity) {
        Subagent.Activity.Running -> WorkStatus.Running
        Subagent.Activity.RequiresAction -> WorkStatus.Waiting
        Subagent.Activity.Failed -> WorkStatus.Failed
        Subagent.Activity.Cancelled -> WorkStatus.Stopped
        Subagent.Activity.Idle, Subagent.Activity.Unknown -> WorkStatus.Completed
    },
    history = listOf(AgentMessage("child-$id", text = listOfNotNull(
        description?.takeIf(String::isNotBlank),
        profile?.let { settings ->
            val model = settings.model.modelLabel().ifBlank { "По умолчанию" }
            val effort = settings.effort.takeIf(String::isNotBlank)?.effortLabel() ?: "Недоступно"
            val source = if (effortOverridden) "для этого задания" else "по умолчанию"
            "Движок · ${settings.engine}\nМодель · $model\nУсилие · $effort ($source)\nДоступ · Только чтение"
        },
        "События субагента ещё не получены.".takeIf { events.isEmpty() },
    ).joinToString("\n\n"), steps = events.steps())),
)

internal fun List<Activity>.children(): List<ChatSubagent> =
    mapNotNull { it.subagent }.distinctBy { it.id }.map { it.chatSubagent() }

internal fun skillChatCapabilities(active: Boolean, enabled: Boolean): ChatCapabilities = ChatCapabilities(
    quotes = false, reply = false, edit = false, quoteOnly = false,
    allowDeferredReading = true, imageEditing = false, inputEnabled = enabled && !active,
    sendEnabled = enabled && !active,
)

internal fun Hypothesis.chatFiles(): List<ChatFile> = fileAttachments.map { it.chatFile() } +
    attachments.map { (name, value) -> ChatFile("legacy-text:$name", name, ChatFile.mediaType(name),
        bytes = value.encodeToByteArray()) } +
    images.map { (name, value) -> ChatFile("legacy-image:$name", name, ChatFile.mediaType(name),
        bytes = runCatching { java.util.Base64.getDecoder().decode(value.substringAfter(",", value)) }.getOrNull()) }

internal fun Hypothesis.withChatDraft(value: ChatDraft): Hypothesis {
    val ids = value.files.map { it.id }.toSet()
    val existing = fileAttachments.associateBy(PromptAttachment::id)
    return copy(draft = value.markdown, fileAttachments = value.files.filter { !it.id.startsWith("legacy-") }
        .filter { it.isManagedSkillFile() }.map { it.promptAttachment(existing[it.id]) },
        attachments = attachments.filterKeys { "legacy-text:$it" in ids },
        images = images.filterKeys { "legacy-image:$it" in ids })
}

internal fun hypothesisTranscript(
    id: String,
    conversation: List<Hypothesis.Exchange>,
    chat: SkillState.DraftChat?,
): ChatSnapshot {
    val messages = buildList<ChatMessage> {
        conversation.forEachIndexed { index, exchange ->
            add(UserMessage("exchange-$index-user", ChatDraft(exchange.instruction)))
            add(AgentMessage("exchange-$index-agent", text = exchange.response,
                steps = exchange.activity.steps(exchange.response)))
        }
        if (chat?.running == true) {
            add(UserMessage("live-user", ChatDraft(chat.instruction)))
            add(AgentMessage("live-agent", steps = chat.events.steps(), status = ReplyStatus.Running))
        } else if (chat?.error != null) add(AgentMessage("error", error = chat.error, status = ReplyStatus.Failed))
    }
    return ChatSnapshot(
        chatId = "hypothesis-$id", messages = messages,
        subagents = (conversation.flatMap { it.activity } + chat?.events.orEmpty()).children(),
        turn = if (chat?.running == true) ChatTurn(ChatAttempt("hypothesis-$id", 1), "live-user",
            "live-agent") else null,
        capabilities = skillChatCapabilities(chat?.running == true, true),
    )
}

internal fun SkillState.AssistantChat.hostedMessages(
    groups: List<List<SkillState.AssistantMessage>>,
    expandedBranches: Set<String>,
): List<ChatMessage> = buildList {
    for (group in groups) {
        val first = group.first()
        if (first.rejected) {
            add(AgentMessage(first.rejectedBranchId))
            if (first.id !in expandedBranches) continue
        }
        for (message in group) addAll(message.chatMessages())
    }
    if (running || error != null || activity.isNotEmpty()) {
        val status = when {
            running -> ReplyStatus.Running
            error != null -> ReplyStatus.Failed
            else -> ReplyStatus.Completed
        }
        add(AgentMessage("live-assistant", error = error, steps = activity.steps(), status = status))
    }
    proposal?.let { add(AgentMessage("proposal-${it.id}")) }
}

private fun SkillState.AssistantMessage.chatMessages(): List<ChatMessage> = buildList {
    if (user && activity.isNotEmpty()) add(AgentMessage("activity-$id", steps = activity.steps(text)))
    add(if (user) UserMessage(id, ChatDraft(text, files = files.map { it.chatFile() }))
        else AgentMessage(id, text = text, files = files.map { it.chatFile() }, steps = activity.steps(text)))
}

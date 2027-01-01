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
import ru.aequicor.uikit.chat.ChatWorkKey
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.UserMessage
import ru.aequicor.uikit.chat.WorkStatus

internal fun Subagent.chatSubagent(): ChatSubagent = ChatSubagent(
    id = id, title = title,
    status = when (activity) {
        Subagent.Activity.Running -> WorkStatus.Running
        Subagent.Activity.RequiresAction -> WorkStatus.Waiting
        Subagent.Activity.Failed -> WorkStatus.Failed
        Subagent.Activity.Cancelled -> WorkStatus.Stopped
        Subagent.Activity.Idle, Subagent.Activity.Unknown -> WorkStatus.Completed
    },
    history = listOf(childReply()),
)

private fun Subagent.childReply(): AgentMessage {
    val status = when (activity) {
        Subagent.Activity.Running, Subagent.Activity.RequiresAction -> ReplyStatus.Running
        Subagent.Activity.Failed -> ReplyStatus.Failed
        Subagent.Activity.Cancelled -> ReplyStatus.Stopped
        Subagent.Activity.Idle, Subagent.Activity.Unknown -> ReplyStatus.Completed
    }
    val reply = events.skillReply("child-$id", status = status)
    val description = listOfNotNull(
        description?.takeIf(String::isNotBlank),
        profile?.let { settings ->
            val model = settings.model.modelLabel().ifBlank { "По умолчанию" }
            val effort = settings.effort.takeIf(String::isNotBlank)?.effortLabel() ?: "Недоступно"
            val source = if (effortOverridden) "для этого задания" else "по умолчанию"
            "Движок · ${settings.engine}\nМодель · $model\nУсилие · $effort ($source)\nДоступ · Только чтение"
        },
        "События субагента ещё не получены.".takeIf { events.isEmpty() },
        reply.text.takeIf(String::isNotBlank),
    ).joinToString("\n\n")
    return reply.copy(text = description)
}

internal fun List<Activity>.children(): List<ChatSubagent> =
    mapNotNull { it.subagent }.distinctBy { it.id }.map { it.chatSubagent() }

/**
 * An explicit set gives the live turn the same per-step controls as AI Studio,
 * even before the first manual expansion. Saved traces may contain only tools.
 */
internal fun ChatSnapshot.skillWorkKeys(): Set<ChatWorkKey> = buildSet {
    for (row in messages) {
        if (row !is AgentMessage || row.status == ReplyStatus.Running) continue
        if (row.text.isBlank() && row.steps.isNotEmpty()) add(ChatWorkKey(row.id))
    }
}

internal fun skillChatCapabilities(active: Boolean, enabled: Boolean): ChatCapabilities = ChatCapabilities(
    quotes = enabled, reply = enabled, edit = false, quoteOnly = false,
    allowDeferredReading = true, imageEditing = false, inputEnabled = enabled && !active,
    sendEnabled = enabled && !active,
)

internal fun Hypothesis.chatFiles(): List<ChatFile> = fileAttachments.map { it.chatFile() } +
    attachments.map { (name, value) -> ChatFile("legacy-text:$name", name, ChatFile.mediaType(name),
        bytes = value.encodeToByteArray()) } +
    images.map { (name, value) -> ChatFile("legacy-image:$name", name, ChatFile.mediaType(name),
        bytes = runCatching { java.util.Base64.getDecoder().decode(value.substringAfter(",", value)) }.getOrNull()) }

internal fun Hypothesis.withChatDraft(value: ChatDraft, text: String = value.markdown): Hypothesis {
    val ids = value.files.map { it.id }.toSet()
    val existing = fileAttachments.associateBy(PromptAttachment::id)
    return copy(draft = text, fileAttachments = value.files.filter { !it.id.startsWith("legacy-") }
        .filter { it.isManagedSkillFile() }.map { it.promptAttachment(existing[it.id]) },
        attachments = attachments.filterKeys { "legacy-text:$it" in ids },
        images = images.filterKeys { "legacy-image:$it" in ids })
}

internal fun hypothesisTranscript(
    id: String,
    conversation: List<Hypothesis.Exchange>,
    chat: SkillState.DraftChat?,
): ChatSnapshot {
    // Reuse the same identities after the store moves the live pair into history.
    val next = "exchange-${conversation.size}"
    val messages = buildList<ChatMessage> {
        conversation.forEachIndexed { index, exchange ->
            add(UserMessage("exchange-$index-user", ChatDraft(exchange.instruction)))
            add(exchange.activity.skillReply("exchange-$index-agent", answer = exchange.response))
        }
        if (chat?.running == true) {
            add(UserMessage("$next-user", ChatDraft(chat.instruction)))
            add(chat.events.skillReply("$next-agent", status = ReplyStatus.Running))
        } else if (chat?.error != null) add(AgentMessage("error", error = chat.error, status = ReplyStatus.Failed))
    }
    return ChatSnapshot(
        chatId = "hypothesis-$id", messages = messages,
        subagents = (conversation.flatMap { it.activity } + chat?.events.orEmpty()).children(),
        turn = if (chat?.running == true) ChatTurn(ChatAttempt("hypothesis-$id", conversation.size + 1L), "$next-user",
            "$next-agent") else null,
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
        add(activity.skillReply("live-assistant", status = status).copy(error = error))
    }
    proposal?.let { add(AgentMessage("proposal-${it.id}")) }
}

private fun SkillState.AssistantMessage.chatMessages(): List<ChatMessage> = buildList {
    if (user && activity.isNotEmpty()) add(activity.skillReply("activity-$id"))
    add(if (user) UserMessage(id, ChatDraft(text, files = files.map { it.chatFile() }))
        else activity.skillReply(id, answer = text).copy(files = files.map { it.chatFile() }))
}

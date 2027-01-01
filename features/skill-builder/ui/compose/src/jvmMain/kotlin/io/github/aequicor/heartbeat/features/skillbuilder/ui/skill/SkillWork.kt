package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.designsystem.chat.HbAuroraChatAdapter
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.OutputKind
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.ToolEvent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.WorkStatus
import ru.aequicor.uikit.components.ai_chat.WorkEntry

internal fun List<Activity>.skillReply(
    id: String,
    answer: String = "",
    status: ReplyStatus = ReplyStatus.Completed,
): AgentMessage {
    val entries = mapNotNull { activity ->
        when {
            activity.isAssessmentPayload() -> null
            activity.kind == "reasoning" && activity.title == "Размышляет" && activity.detail.isBlank() -> null
            activity.kind == "message" -> activity.messageText().takeIf {
                it.isNotBlank() && it.trim() != answer.trim()
            }?.let { WorkEntry.Text(activity.id, it) }
            else -> HbAuroraChatAdapter.entry(activity.chatToolEvent())
        }
    }
    // Existing experiment links address a stage by phase and its first event.
    val stageIds = if (id == "live-assistant") mapOf() else associate { it.id to "${it.phase}-${it.id}" }
    return HbAuroraChatAdapter.transcript(id, entries, status, answer, stageIds)
}

private fun Activity.messageText(): String = detail.ifBlank { title }

private fun Activity.isAssessmentPayload(): Boolean {
    if (phase != "Оценка" || kind != "message") return false
    val text = messageText().trimStart()
    return text.startsWith("{") || text.startsWith("[{") || text.startsWith("```json", ignoreCase = true)
}

private fun Activity.workStatus(): WorkStatus = when (status.lowercase()) {
    "running", "in_progress", "started" -> WorkStatus.Running
    "failed", "error" -> WorkStatus.Failed
    "cancelled", "canceled", "stopped" -> WorkStatus.Stopped
    "waiting", "pending" -> WorkStatus.Waiting
    else -> WorkStatus.Completed
}

/** Saved wizard logs use ActivityTool's Russian captions instead of the original ACP operation. */
private fun Activity.displayKind(): ToolKind = when {
    kind == "reasoning" -> ToolKind.Think
    kind != "tool" -> ToolKind.fromAcp(kind.lowercase())
    detail.startsWith("$ ") -> ToolKind.Execute
    title.startsWith("Завершил поиск") || title.startsWith("Ищет ") -> ToolKind.Search
    else -> when (title.substringBefore(' ')) {
        "Читает", "Прочитал" -> ToolKind.Read
        "Редактирует", "Изменил" -> ToolKind.Edit
        "Перемещает", "Переместил" -> ToolKind.Move
        "Удаляет", "Удалил" -> ToolKind.Delete
        else -> ToolKind.Other
    }
}

private fun Activity.chatToolEvent(): ToolEvent {
    val type = displayKind()
    val readPath = files.singleOrNull()?.takeIf { type == ToolKind.Read && detail.isNotBlank() }
    val (command, body) = toolDetails(type)
    return HbAuroraChatAdapter.event(
        id = id, title = if (type == ToolKind.Think) "Размышления" else title,
        status = workStatus(), kind = type, details = body,
        format = if (readPath != null || type == ToolKind.Search) OutputKind.Text else OutputKind.Markdown,
        command = command,
        summary = files.takeIf { readPath == null }?.joinToString("\n"),
        subagentId = subagent?.id,
        detailLabel = when {
            readPath != null -> "Файл: $readPath"
            detail.isBlank() && files.isNotEmpty() -> "Файлы"
            else -> null
        },
    )
}

private data class ToolDetails(val command: String?, val body: String)

private fun Activity.toolDetails(type: ToolKind): ToolDetails = when {
    type == ToolKind.Think -> ToolDetails(null, listOf(title, detail).filter(String::isNotBlank)
        .distinct().joinToString("\n\n"))
    !detail.startsWith("$ ") -> ToolDetails(null, detail)
    else -> {
        val lines = detail.removePrefix("$ ").split('\n')
        val end = lines.indices.firstOrNull { it > 0 && !lines[it].startsWith("> ") } ?: lines.size
        val command = lines.take(end).joinToString("\n").replace("\n> ", "\n")
        ToolDetails(command, lines.drop(end).joinToString("\n"))
    }
}

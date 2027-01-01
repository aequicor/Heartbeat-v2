package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolEvent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.WorkStatus
import ru.aequicor.uikit.chat.WorkStep

/**
 * The same turn boundaries as AI Studio's toChatTurn. While a turn is running
 * a message can still be followed by a call. Keep it in the timeline until the
 * terminal state determines which trailing text is the final answer.
 */
internal fun List<Activity>.skillReply(
    id: String,
    answer: String = "",
    status: ReplyStatus = ReplyStatus.Completed,
): AgentMessage {
    val visible = filterNot { it.isAssessmentPayload() }
    val lastWork = visible.indexOfLast { it.kind != "message" }
    val work = SkillWork()
    val live = status == ReplyStatus.Running
    val tail = mutableListOf<String>()
    visible.forEachIndexed { index, event ->
        if (event.kind != "message") {
            work.call(event)
            return@forEachIndexed
        }
        val text = event.messageText()
        if (text.isBlank() || text.trim() == answer.trim()) return@forEachIndexed
        if (live || index < lastWork) work.comment(text) else tail.add(text)
    }
    val result = tail.joinToString("\n\n")
    // Restored reports can already contain the final chunks, with whitespace
    // normalized by the engine. Preserve genuinely separate commentary once.
    if (answer.isNotBlank() && tail.isNotEmpty() && !tail.all(answer::contains)) work.comment(result)
    return AgentMessage(
        id = id,
        text = answer.ifBlank { result },
        status = status,
        steps = work.finish(status),
        interim = work.preparation,
    )
}

private fun Activity.messageText(): String = detail.ifBlank { title }

private fun Activity.isAssessmentPayload(): Boolean {
    if (phase != "Оценка" || kind != "message") return false
    val text = messageText().trimStart()
    return text.startsWith("{") || text.startsWith("[{") || text.startsWith("```json", ignoreCase = true)
}

private class SkillWork {
    private val initial = mutableListOf<String>()
    private val events = mutableListOf<ToolEvent>()
    private val summaries = mutableListOf<String>()
    private val steps = mutableListOf<WorkStep>()
    private var phase = ""

    val preparation: String? get() = initial.takeIf { it.isNotEmpty() }?.joinToString("\n\n")

    fun comment(text: String) {
        if (events.isEmpty()) initial.add(text) else summaries.add(text)
    }

    fun call(event: Activity) {
        if (summaries.isNotEmpty() || phase != event.phase) flush(WorkStatus.Completed)
        phase = event.phase
        events.add(event.chatToolEvent())
    }

    fun finish(status: ReplyStatus): List<WorkStep> {
        flush(when (status) {
            ReplyStatus.Running -> WorkStatus.Running
            ReplyStatus.Completed -> WorkStatus.Completed
            ReplyStatus.Failed -> WorkStatus.Failed
            ReplyStatus.Stopped -> WorkStatus.Stopped
        })
        return steps
    }

    private fun flush(fallback: WorkStatus) {
        if (events.isEmpty()) return
        val type = events.firstOrNull { it.kind != ToolKind.Think }?.kind
        val state = when {
            fallback != WorkStatus.Completed -> fallback
            events.any { it.status == WorkStatus.Failed } -> WorkStatus.Failed
            events.any { it.status == WorkStatus.Stopped } -> WorkStatus.Stopped
            events.any { it.status == WorkStatus.Running } -> WorkStatus.Running
            else -> fallback
        }
        steps.add(WorkStep(
            id = "$phase-${events.first().id}",
            title = type.stageTitle(),
            status = state,
            events = events.toList(),
            summary = summaries.takeIf { it.isNotEmpty() }?.joinToString("\n\n"),
        ))
        events.clear()
        summaries.clear()
    }
}

private fun ToolKind?.stageTitle(): String = when (this) {
    null, ToolKind.Think -> "Размышления"
    ToolKind.Read -> "Просмотр файлов"
    ToolKind.Edit, ToolKind.Delete, ToolKind.Move -> "Работа с файлами"
    ToolKind.Search -> "Поиск по проекту"
    ToolKind.Execute -> "Работа в терминале"
    ToolKind.Fetch, ToolKind.SwitchMode, ToolKind.Other -> "Работа по запросу"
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
    title.startsWith("Завершил поиск") -> ToolKind.Search
    else -> when (title.substringBefore(' ')) {
        "Читает", "Прочитал" -> ToolKind.Read
        "Ищет" -> ToolKind.Search
        "Редактирует", "Изменил" -> ToolKind.Edit
        "Перемещает", "Переместил" -> ToolKind.Move
        "Удаляет", "Удалил" -> ToolKind.Delete
        else -> ToolKind.Other
    }
}

private fun Activity.chatToolEvent(): ToolEvent {
    val type = displayKind()
    val readPath = files.singleOrNull()?.takeIf { type == ToolKind.Read && detail.isNotBlank() }
    return ToolEvent(
        id = id, title = if (type == ToolKind.Think) "Размышления" else title,
        status = workStatus(), kind = type,
        content = toolContent(type, readPath), subagentId = subagent?.id,
        detailLabel = when {
            readPath != null -> "Файл: $readPath"
            detail.isBlank() && files.isNotEmpty() -> "Файлы"
            else -> null
        },
    )
}

private fun Activity.toolContent(type: ToolKind, readPath: String?): List<ToolContent> = buildList {
    when {
        type == ToolKind.Think -> {
            val thought = listOf(title, detail).filter(String::isNotBlank).distinct().joinToString("\n\n")
            if (thought.isNotBlank()) add(ToolContent.Markdown(thought))
        }
        type == ToolKind.Execute && detail.startsWith("$ ") -> {
            val command = detail.substringBefore('\n').removePrefix("$ ")
            add(ToolContent.Console(command, detail.substringAfter('\n', "")))
        }
        readPath != null -> add(ToolContent.Text(detail))
        detail.isNotBlank() -> add(ToolContent.Markdown(detail))
    }
    if (files.isNotEmpty() && readPath == null) add(ToolContent.Text(files.joinToString("\n")))
}

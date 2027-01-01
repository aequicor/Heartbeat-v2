package io.github.aequicor.heartbeat.designsystem.chat

import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.OutputKind
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolEvent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.WorkStatus
import ru.aequicor.uikit.chat.WorkStep
import ru.aequicor.uikit.components.ai_chat.WorkEntry
import ru.aequicor.uikit.components.ai_chat.workMessage

/** The host supplies safe display data and stable IDs. Aurora owns grouping, disclosure and stage labels. */
public object HbAuroraChatAdapter {
    public fun event(
        id: String,
        title: String,
        status: WorkStatus,
        kind: ToolKind,
        details: String,
        format: OutputKind = OutputKind.Text,
        command: String? = null,
        directory: String? = null,
        summary: String? = null,
        files: List<ChatFile> = listOf(),
        subagentId: String? = null,
        detailLabel: String? = null,
    ): ToolEvent {
        val content = buildList<ToolContent> {
            if (command != null) add(ToolContent.Console(command, details, workingDirectory = directory))
            else if (details.isNotBlank()) add(format.content(details))
            if (!summary.isNullOrBlank() && summary != details) add(ToolContent.Text(summary))
            if (kind == ToolKind.Search && isEmpty() && files.isEmpty()) {
                val query = title.substringAfter('«', "").substringBeforeLast('»')
                if (query.isNotBlank()) add(ToolContent.Text("Запрос · $query"))
                else if (status == WorkStatus.Completed) add(ToolContent.Text("Движок не передал подробности поиска."))
            }
            for (file in files) add(if (file.image) ToolContent.Image(file) else ToolContent.File(file))
        }
        return ToolEvent(id, title, status, kind, content, subagentId, detailLabel)
    }

    private fun OutputKind.content(details: String): ToolContent = when (this) {
        OutputKind.Text -> ToolContent.Text(details)
        OutputKind.Markdown -> ToolContent.Markdown(details)
        OutputKind.Code -> ToolContent.Code(details)
        OutputKind.Diff -> ToolContent.Diff(details)
    }

    /** A saved answer can include several final streaming chunks. Keep distinct earlier comments once. */
    public fun transcript(
        id: String,
        entries: List<WorkEntry>,
        status: ReplyStatus,
        answer: String = "",
        stageIds: Map<String, String> = mapOf(),
    ): AgentMessage {
        val cut = if (status == ReplyStatus.Running) entries.size else entries.indexOfLast { it is WorkEntry.Item } + 1
        val tail = entries.drop(cut).filterIsInstance<WorkEntry.Text>().map { it.text }
        val history = entries.take(cut).toMutableList()
        val result = answer.ifBlank { tail.joinToString("\n\n") }
        if (answer.isNotBlank() && !tail.all(answer::contains)) history.addAll(entries.drop(cut))
        // Keep the terminal answer separate so a last intermediate summary cannot become the answer.
        if (status == ReplyStatus.Completed && result.isNotBlank()) history.add(WorkEntry.Text("answer:$id", result))
        val projected = workMessage(id, history, status)
        val steps = projected.steps.mapIndexed { index, step ->
            val active = index == projected.steps.lastIndex && status == ReplyStatus.Running
            step.copy(id = stageIds[step.id] ?: if (index == 0) "initial" else step.id,
                status = if (active) WorkStatus.Running else step.status)
        }
        return reply(id, result, status, steps, projected.interim)
    }

    /** Restored steps keep their addresses for references, subagent links and disclosure state. */
    public fun reply(
        id: String,
        text: String,
        status: ReplyStatus,
        steps: List<WorkStep>,
        interim: String?,
    ): AgentMessage {
        val visible = if (status == ReplyStatus.Running && steps.isEmpty() && text.isBlank()) {
            listOf(WorkStep("initial", "", WorkStatus.Running))
        } else steps
        return AgentMessage(id, text, steps = visible, status = status, interim = interim)
    }

    public fun entry(event: ToolEvent): WorkEntry.Item = WorkEntry.Item(event, when (event.kind) {
        ToolKind.Read -> "Просмотр файлов"
        ToolKind.Edit, ToolKind.Delete, ToolKind.Move -> "Работа с файлами"
        ToolKind.Search -> "Поиск по проекту"
        ToolKind.Execute -> "Работа в терминале"
        else -> ""
    })
}

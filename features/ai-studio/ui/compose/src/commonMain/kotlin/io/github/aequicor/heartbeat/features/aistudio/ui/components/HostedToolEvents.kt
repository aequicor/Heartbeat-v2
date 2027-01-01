package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolEvent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.WorkStatus
import ru.aequicor.uikit.chat.WorkStep

private fun Screen.StepStatus.hostedStatus(): WorkStatus = when (this) {
    Screen.StepStatus.Current -> WorkStatus.Running
    Screen.StepStatus.Done -> WorkStatus.Completed
    Screen.StepStatus.Stopped -> WorkStatus.Stopped
    Screen.StepStatus.Failed -> WorkStatus.Failed
}

internal fun Screen.Step.hostedStep(messageId: String, subagents: List<Screen.Subagent>): WorkStep = WorkStep(
    id = id,
    title = if (status == Screen.StepStatus.Current) activeTitle else title,
    status = status.hostedStatus(),
    events = events.map { it.hostedEvent(messageId, id, subagents) },
    summary = listOfNotNull(details.takeIf { it.isNotBlank() }, result?.takeIf { it.isNotBlank() })
        .distinct().joinToString("\n").takeIf { it.isNotEmpty() },
)

private fun Screen.WorkEvent.hostedEvent(messageId: String, stepId: String,
    subagents: List<Screen.Subagent>): ToolEvent {
    val child = subagents.firstOrNull { agent ->
        agent.work?.let { it.messageId == messageId && it.stepId == stepId && it.eventId == id } == true
    }
    return ToolEvent(id, visibleTitle ?: summary, status.hostedStatus(), toolKind(), toolContent(messageId),
        subagentId = child?.chatId, detailLabel = detailLabel)
}

private fun Screen.WorkEvent.toolKind(): ToolKind =
    operation?.let { ToolKind.fromAcp(it.name.lowercase()) } ?: when (kind) {
        Screen.WorkEventKind.Thinking -> ToolKind.Think
        Screen.WorkEventKind.Search -> ToolKind.Search
        Screen.WorkEventKind.File -> ToolKind.Read
        Screen.WorkEventKind.Check -> if (command != null) ToolKind.Execute else ToolKind.Other
    }

private fun Screen.WorkEvent.toolContent(messageId: String): List<ToolContent> = buildList {
    val commandLine = command
    if (commandLine != null) add(ToolContent.Console(commandLine, details, workingDirectory = detailLabel))
    else if (details.isNotBlank()) add(formattedDetails())
    val hasSeparateSummary = summary != details && summary != visibleTitle && summary != detailLabel
    if (hasSeparateSummary && summary.isNotBlank()) add(ToolContent.Text(summary))
    files.forEach { file ->
        val mapped = file.hostedFile().copy(ownerMessageId = messageId)
        add(if (mapped.image) ToolContent.Image(mapped) else ToolContent.File(mapped))
    }
}

private fun Screen.WorkEvent.formattedDetails(): ToolContent = when (detailsFormat) {
    Screen.DetailFormat.Plain -> ToolContent.Text(details)
    Screen.DetailFormat.Markdown -> ToolContent.Markdown(details)
    Screen.DetailFormat.Code -> ToolContent.Code(details)
    Screen.DetailFormat.Diff -> ToolContent.Diff(details)
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.designsystem.chat.HbAuroraChatAdapter
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.OutputKind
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
    return HbAuroraChatAdapter.event(
        id, visibleTitle ?: summary, status.hostedStatus(), toolKind(), details,
        format = when (detailsFormat) {
            Screen.DetailFormat.Plain -> OutputKind.Text
            Screen.DetailFormat.Markdown -> OutputKind.Markdown
            Screen.DetailFormat.Code -> OutputKind.Code
            Screen.DetailFormat.Diff -> OutputKind.Diff
        },
        command = command, directory = detailLabel,
        summary = summary.takeUnless { it == visibleTitle || it == detailLabel },
        files = files.map { it.hostedFile().copy(ownerMessageId = messageId) },
        subagentId = child?.chatId, detailLabel = detailLabel,
    )
}

private fun Screen.WorkEvent.toolKind(): ToolKind =
    operation?.let { ToolKind.fromAcp(it.name.lowercase()) } ?: when (kind) {
        Screen.WorkEventKind.Thinking -> ToolKind.Think
        Screen.WorkEventKind.Search -> ToolKind.Search
        Screen.WorkEventKind.File -> ToolKind.Read
        Screen.WorkEventKind.Check -> if (command != null) ToolKind.Execute else ToolKind.Other
    }

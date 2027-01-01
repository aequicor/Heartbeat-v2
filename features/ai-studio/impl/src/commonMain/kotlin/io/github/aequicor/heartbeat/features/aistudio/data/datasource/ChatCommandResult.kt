package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.CommandDiagnostics
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aiengine.api.session.chatCommand
import io.github.aequicor.heartbeat.features.aiengine.api.session.commandDiagnostics
import io.github.aequicor.heartbeat.features.aiengine.api.session.maskCommandSecrets
import io.github.aequicor.heartbeat.features.aiengine.api.session.safeCommandLine
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry.Event
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry.ToolOperation

/** A response can complete after a failed command, even when the agent successfully retries it. */
internal fun List<Event>.stageStatus(fallback: StepStatus): StepStatus = when {
    fallback != StepStatus.Done -> fallback
    any { it.status == StepStatus.Failed } -> StepStatus.Failed
    any { it.status == StepStatus.Stopped } -> StepStatus.Stopped
    else -> fallback
}

internal fun ToolCall.toCommandEvent(
    visible: List<ToolOutput>,
    files: List<ChatAttachment>,
    turnStatus: StepStatus,
): Event {
    val diagnostics = commandDiagnostics()
    val pending = status == ToolCallStatus.PENDING || status == ToolCallStatus.IN_PROGRESS
    val missing = pending && turnStatus != StepStatus.Current
    val state = commandStatus(missing, diagnostics.warning)
    val caption = when {
        missing -> "Итог не получен"
        diagnostics.interrupted -> "Отменено через Ctrl+C"
        diagnostics.warning -> "В выводе есть ошибки"
        state == StepStatus.Stopped -> "Отменено"
        else -> null
    }
    val label = title.maskCommandSecrets()
    val details = diagnostics.details(visible, command != null, caption, pending)
    return Event(
        id, label, caption ?: label, details, ChatHistoryEntry.EventKind.Check, state,
        workingDirectory, ChatHistoryEntry.DetailFormat.Plain, null, ToolOperation.EXECUTE,
        chatCommand(), files,
    )
}

private fun ToolCall.commandStatus(missing: Boolean, warning: Boolean): StepStatus = when (status) {
    ToolCallStatus.PENDING, ToolCallStatus.IN_PROGRESS -> if (missing) StepStatus.Stopped else StepStatus.Current
    ToolCallStatus.CANCELLED -> StepStatus.Stopped
    ToolCallStatus.FAILED -> StepStatus.Failed
    ToolCallStatus.COMPLETED -> if (warning) StepStatus.Failed else StepStatus.Done
}

/** Only persist bounded diagnostics from the stream. Preserve separately supplied display content. */
private fun CommandDiagnostics.details(
    visible: List<ToolOutput>,
    hasCommand: Boolean,
    caption: String?,
    pending: Boolean,
): String = buildList {
    if (caption != null) add(caption)
    if (pending && interruptSent) add("Передано Ctrl+C")
    for (item in visible) {
        if (item is ToolOutput.Command || item is ToolOutput.Terminal && hasCommand) continue
        val text = item.display().safeLines()
        if (text.isNotBlank()) add(text)
    }
    for (message in messages) if (message !in this) add(message)
    if (exitCode != null) add("Код возврата $exitCode")
}.joinToString("\n")

private fun String.safeLines(): String = lineSequence().joinToString("\n") { it.safeCommandLine() }

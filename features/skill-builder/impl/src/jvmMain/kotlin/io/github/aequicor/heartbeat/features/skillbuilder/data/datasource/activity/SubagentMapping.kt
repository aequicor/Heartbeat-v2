package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSubagents
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets

private const val EventLimit = 200

internal fun SessionSubagents.Subagent.toSubagent(directory: String): Subagent = Subagent(
    id = id,
    title = title?.takeIf(String::isNotBlank)?.redactSecrets() ?: "Субагент",
    description = description?.redactSecrets(),
    activity = when (activity) {
        SessionSubagents.Activity.Running -> Subagent.Activity.Running
        SessionSubagents.Activity.RequiresAction -> Subagent.Activity.RequiresAction
        SessionSubagents.Activity.Idle -> Subagent.Activity.Idle
        SessionSubagents.Activity.Unknown -> Subagent.Activity.Unknown
    },
    events = items.takeLast(EventLimit).mapNotNull { item ->
        when (item) {
            is SessionTimelineItem.ToolCall -> if (item.isReasoningMarker()) null else {
                item.activity(previous = null, directory, "Субагент")
            }
            is SessionTimelineItem.AgentMessage -> if (item.reasoning) null else message(
                item, "Агент", running = activity == SessionSubagents.Activity.Running,
            )
            is SessionTimelineItem.UserMessage -> message(item, "Запрос", running = false)
            else -> null
        }
    },
)

private fun message(
    item: SessionTimelineItem,
    title: String,
    running: Boolean,
): ExecutionResult.Activity {
    val id = when (item) {
        is SessionTimelineItem.AgentMessage -> item.id
        is SessionTimelineItem.UserMessage -> item.id
        else -> ""
    }
    val text = when (item) {
        is SessionTimelineItem.AgentMessage -> item.content
        is SessionTimelineItem.UserMessage -> item.content
        else -> listOf()
    }.filterIsInstance<SessionContent.Text>().joinToString("\n") { it.text }.redactSecrets()
    return ExecutionResult.Activity(
        id = id,
        phase = "Субагент",
        kind = "message",
        title = text.lineSequence().firstOrNull()?.trim()?.takeIf(String::isNotBlank) ?: title,
        detail = text,
        status = if (running) "running" else "done",
    )
}

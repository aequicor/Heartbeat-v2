package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.maskCommandSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import java.lang.ref.WeakReference
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val ClockFormat = DateTimeFormatter.ofPattern("HH:mm:ss")
private val Open = setOf("pending", "running")

/** One mapper per agent turn. Revisions of an item share the same row and timestamp. */
internal class ExecutionActivityMapper(
    private val round: String,
    private val phase: String,
    private val directory: String,
    private val submitted: (String) -> Boolean,
    private val emit: (Activity) -> Unit,
) {

    private val rows = mutableMapOf<String, Activity>()
    private val observed = mutableMapOf<String, WeakReference<SessionTimelineItem>>()
    private var open = setOf<String>()
    private var notices = 0

    fun connection(message: String, restored: Boolean) {
        val status = if (restored) "done" else "running"
        update("transport", Activity("", phase, "connection", message, status = status))
    }

    /** A decision of the master inside a turn, such as stopping a call that outlived its time limit. */
    fun notice(message: String) {
        update("${notices++}", Activity("", phase, "notice", message, status = "done"))
    }

    fun observe(state: SessionState, pending: List<AgentRequest>) {
        items(state)
        pending.forEach { request ->
            val title = when {
                request.sending -> "Передаёт ответ в сессию"
                request.permission -> "Запрашивает разрешение"
                else -> "Ждёт ответа на вопрос"
            }
            val command = request.command?.let {
                if (phase == AssistantPhase) it.maskCommandSecrets() else it.activityCommand(directory)
            }
            val text = if (command.isNullOrBlank()) request.title.activityTitle() else command.commandReceipt()
            val files = listOfNotNull(request.readPath?.activityPath(directory))
            val status = if (request.sending) "running" else "pending"
            update(request.id, Activity("", phase, "request", title, text, status, files = files))
        }
        val active = pending.map { it.id }.toSet()
        (open - active).forEach { closeRequest(it) }
        open = active
    }

    private fun closeRequest(id: String) {
        val previous = rows["request:$id"] ?: return
        val title = if (submitted(id)) "Ответ передан в сессию" else "Запрос закрыт"
        update(id, previous.copy(title = title, status = "done"))
    }

    private fun items(state: SessionState) {
        val all = state.messages.items
        val items = if (phase == AssistantPhase || phase == SubagentPhase) {
            all.drop(all.indexOfLast { it is SessionTimelineItem.UserMessage } + 1)
        } else all
        val streaming = state.turn?.status == SessionTurn.Status.Running
        for (item in items) {
            when (item) {
                is SessionTimelineItem.AgentMessage -> {
                    message(item, streaming && item === items.lastOrNull(), item.reasoning)
                }
                is SessionTimelineItem.ToolCall -> {
                    if (!item.isReasoningMarker()) tool(item)
                    else if (phase == AssistantPhase || phase == SubagentPhase) {
                        val active = streaming && item === items.lastOrNull() &&
                            item.status in setOf(ToolCallStatus.PENDING, ToolCallStatus.IN_PROGRESS)
                        val status = if (active) "running" else "done"
                        update("marker:${item.id}", Activity("", phase, "reasoning", "Размышляет", status = status))
                    }
                }
                else -> Unit
            }
        }
    }

    private fun message(item: SessionTimelineItem.AgentMessage, streaming: Boolean, reasoning: Boolean) {
        val key = "${if (reasoning) "reasoning" else "message"}:${item.id}"
        val status = if (streaming) "running" else "done"
        if (observed[key]?.get() === item && rows[key]?.status == status) return
        observed[key] = WeakReference(item)
        val separator = if (phase == AssistantPhase || phase == SubagentPhase) "" else "\n"
        val text = item.content.filterIsInstance<SessionContent.Text>().joinToString(separator) { it.text }
            .activityMessage(phase, reasoning)
        if (text.isNotBlank()) {
            update(item.id, Activity("", phase, if (reasoning) "reasoning" else "message", text, status = status))
        }
    }

    private fun tool(item: SessionTimelineItem.ToolCall) {
        val key = "tool:${item.id}"
        if (observed[key]?.get() === item) return
        observed[key] = WeakReference(item)
        update(item.id, item.activity(rows[key], directory, phase))
    }

    private fun update(native: String, incoming: Activity) {
        val key = "${incoming.kind}:$native"
        val previous = rows[key]
        val change = incoming.copy(
            id = previous?.id ?: "acp:$round:$phase:${rows.size}",
            time = previous?.time ?: LocalTime.now().format(ClockFormat),
        )
        if (change != previous) {
            rows[key] = change
            emit(change)
        }
    }

    fun finish(state: SessionState, outcome: String) {
        items(state)
        for ((key, item) in rows.filterValues { it.status in Open }) {
            val resolved = when {
                item.kind == "request" -> item.copy(title = "Запрос закрыт", status = outcome)
                item.kind == "tool" -> item.copy(
                    title = when (outcome) {
                        "failed" -> "Ошибка сеанса · итог не получен"
                        "cancelled" -> "Отменено · итог не получен"
                        else -> "Итог не получен"
                    },
                    detail = item.detail.ifBlank { item.title },
                    status = if (outcome == "done") "" else outcome,
                )
                else -> item.copy(status = outcome)
            }
            update(key.substringAfter(':'), resolved)
        }
    }
}

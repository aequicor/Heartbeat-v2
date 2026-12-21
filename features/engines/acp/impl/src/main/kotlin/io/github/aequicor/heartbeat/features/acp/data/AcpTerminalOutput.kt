package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val OutputLimit = 64 * 1024
private const val HeadSize = 8 * 1024
private const val Gap = "\n…\n"
private val InterruptLine = Regex("""(?m)^\x03$""")

/** Codex ACP v1 streams a merged terminal transcript. A content replacement must not reset that stream. */
internal fun ToolCall.withTerminalOutput(toolId: String, meta: JsonElement?, previous: ToolCall?): ToolCall {
    val declared = output.filterIsInstance<ToolOutput.Terminal>().firstOrNull()
    val previousTerminal = previous?.output?.filterIsInstance<ToolOutput.Terminal>()?.firstOrNull()
    val terminal = declared ?: previousTerminal
    val terminalId = terminal?.id ?: toolId
    val fields = (meta as? JsonObject)?.takeIf { kind == ToolCallKind.EXECUTE || terminal != null }
    val delta = fields?.terminalEvent("terminal_output_delta", terminalId)?.text("data")
    val exit = fields?.terminalEvent("terminal_exit", terminalId)
    val same = previous?.takeIf { (previousTerminal?.id ?: toolId) == terminalId }
    val prior = same?.output?.filterIsInstance<ToolOutput.Command>()?.lastOrNull()
    if (delta == null && exit == null && prior == null) return this

    val code = (exit?.get("exit_code") as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
    val transcript = prior?.stdout.orEmpty().appendOutput(delta.orEmpty())
    val command = ToolOutput.Command(transcript, "", code ?: prior?.exitCode)
    return copy(
        output = buildList {
            addAll(output.filterNot { it is ToolOutput.Command })
            if (declared == null && terminal != null) add(terminal)
            add(command)
        },
        status = terminalStatus(command, same?.status, exit?.text("signal")),
    )
}

/** Some adapters deliver the process exit and tool status in separate updates. */
private fun ToolCall.terminalStatus(
    command: ToolOutput.Command,
    previous: ToolCallStatus?,
    signal: String?,
): ToolCallStatus {
    val failed = status == ToolCallStatus.FAILED || (command.exitCode ?: 0) != 0
    return when {
        signal == "SIGINT" || previous == ToolCallStatus.CANCELLED -> ToolCallStatus.CANCELLED
        failed && InterruptLine.containsMatchIn(command.stdout) -> ToolCallStatus.CANCELLED
        failed -> ToolCallStatus.FAILED
        command.exitCode == 0 -> ToolCallStatus.COMPLETED
        else -> status
    }
}

private fun JsonObject.terminalEvent(key: String, id: String): JsonObject? =
    (get(key) as? JsonObject)?.takeIf { it.text("terminal_id") == id }

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Keep initial shell diagnostics as well as the final build result, even for long-running tasks. */
private fun String.appendOutput(delta: String): String {
    if (length + delta.length <= OutputLimit) return this + delta
    val head = if (length >= HeadSize) take(HeadSize) else this + delta.take(HeadSize - length)
    val tailSize = OutputLimit - HeadSize - Gap.length
    return head + Gap + takeLast((tailSize - delta.length).coerceAtLeast(0)) + delta.takeLast(tailSize)
}

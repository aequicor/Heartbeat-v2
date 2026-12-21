package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aiengine.api.session.commandDiagnostics
import io.github.aequicor.heartbeat.features.aiengine.api.session.safeCommandLine

private const val MaxFiles = 12
private const val OutputWindow = 8192
private const val LineWindow = 512
private val ReadPath = Regex("""^(?:Read file|List files in) '(.+)'$""")
private val SearchPath = Regex("""^([\p{L}\p{N} _./\\-]{1,240}\.[\w-]{1,12})(?::\d+:|$)""")

internal data class ActivityOutput(
    val text: String = "",
    val warning: Boolean = false,
    val interrupted: Boolean = false,
)

internal fun ToolCall.activityFiles(directory: String): List<String> = sequence {
    yieldAll(paths)
    inputPath?.let { yield(it) }
    output.filterIsInstance<ToolOutput.Diff>().forEach { yield(it.path) }
    ReadPath.matchEntire(title)?.let { yield(it.groupValues[1]) }
    if (kind == ToolCallKind.SEARCH) {
        yieldAll(searchLines().mapNotNull { SearchPath.find(it)?.groupValues?.get(1) })
    }
}.mapNotNull { it.activityPath(directory) }.distinct().take(MaxFiles).toList()

/** Show diagnostics and receipts only. File bodies, patches, shell transcripts and MCP payloads stay out of the log. */
internal fun ToolCall.activityOutput(): ActivityOutput {
    val diagnostics = commandDiagnostics()
    val text = buildList {
        diagnostics.exitCode?.let { add("Код выхода · $it") }
        addAll(diagnostics.messages)
        if (diagnostics.interruptSent && status == ToolCallStatus.IN_PROGRESS) add("Передано Ctrl+C")
        if (diagnostics.interrupted) add("Команда прервана через Ctrl+C")
    }.joinToString("\n")
    return ActivityOutput(text, diagnostics.warning, diagnostics.interrupted)
}

private fun ToolCall.searchLines(): Sequence<String> = sequence {
    for (part in output) {
        when (part) {
            is ToolOutput.Command -> {
                yield(part.stderr)
                yield(part.stdout)
            }
            is ToolOutput.Content -> (part.value as? SessionContent.Text)?.let { yield(it.text) }
            else -> Unit
        }
    }
}.flatMap { it.searchWindow() }
    .filter { it.length <= LineWindow }.map { it.safeCommandLine().trim() }.filter { it.isNotBlank() }

/** Discard partial lines so a truncated match cannot be mistaken for a file path. */
private fun String.searchWindow(): Sequence<String> = if (length <= OutputWindow * 2) {
    lineSequence()
} else {
    take(OutputWindow).substringBeforeLast('\n', "").lineSequence() + takeLast(OutputWindow).lineSequence().drop(1)
}

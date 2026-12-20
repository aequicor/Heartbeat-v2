package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput

private const val MaxFiles = 12
private const val OutputWindow = 8192
private const val OutputLimit = 4
private const val DiagnosticLength = 190
private const val LineWindow = 512
private val ReadPath = Regex("""^(?:Read file|List files in) '(.+)'$""")
private val SearchPath = Regex("""^([\p{L}\p{N} _./\\-]{1,240}\.[\w-]{1,12})(?::\d+:|$)""")
private val Exit = Regex("""(?i)^\[?(?:process exited with code|exit code|код выхода):?\s*(-?\d+)]?$""")
private val Summary = Regex(
    """(?i)^(?:BUILD (?:SUCCESSFUL|FAILED)\b|FAILURE: Build failed\b|[0-9]+ tests? (?:completed|passed|failed)\b|""" +
        """Tests?:\s+\d+|Test Suites:\s+\d+|Tests run:\s+\d+|(?:e|error|fatal|ошибка):\s+|""" +
        """\S+\.(?:kt|kts|java|tsx?|jsx?):\d+.*(?:error|ошибка)|>\s+Task .* FAILED$)""",
)
private val Failure = Regex(
    """(?iu)(?<![\p{L}\p{N}_])(?:permission denied|no such file or directory|command not found|access denied|""" +
        """operation not permitted|timed out|AccessDeniedException|CommandNotFoundException|""" +
        """UnauthorizedAccessException|DirUnauthorizedAccessError|PermissionDenied|""" +
        """Error loading java\.security file|app runtime provisioning service is unavailable|""" +
        """не распознано как имя|недостаточно прав|отказано в доступе|файл не найден)""",
)

internal fun ToolCall.activityFiles(directory: String): List<String> = sequence {
    yieldAll(paths)
    inputPath?.let { yield(it) }
    output.filterIsInstance<ToolOutput.Diff>().forEach { yield(it.path) }
    ReadPath.matchEntire(title)?.let { yield(it.groupValues[1]) }
    if (kind == ToolCallKind.SEARCH) {
        yieldAll(outputLines().mapNotNull { SearchPath.find(it)?.groupValues?.get(1) })
    }
}.mapNotNull { it.activityPath(directory) }.distinct().take(MaxFiles).toList()

/** Show diagnostics and receipts only. File bodies, patches, shell transcripts and MCP payloads stay out of the log. */
internal fun ToolCall.activityOutput(): String {
    val command = output.filterIsInstance<ToolOutput.Command>().lastOrNull()
    val terminal = kind == ToolCallKind.EXECUTE || command != null
    val failed = status == ToolCallStatus.FAILED
    if (!terminal && !failed) return ""
    val lines = outputLines()
    val code = command?.exitCode ?: lines.mapNotNull { Exit.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
        .firstOrNull()
    val diagnostics = lines.filter { Summary.containsMatchIn(it) || failed && Failure.containsMatchIn(it) }
        .map { it.bounded(DiagnosticLength) }.distinct().take(OutputLimit)
    return buildList {
        if (code != null) add("Код выхода · $code")
        addAll(diagnostics)
    }.joinToString("\n")
}

private fun ToolCall.outputLines(): Sequence<String> = sequence {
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
}.flatMap { it.takeLast(OutputWindow).lineSequence() }
    .map { it.take(LineWindow).safeLine().trim() }.filter { it.isNotBlank() }

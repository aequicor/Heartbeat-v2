package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.evidence

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.redactSecrets

private const val DiagnosticLimit = 360
private val Ansi = Regex("""\x1B\[[0-?]*[ -/]*[@-~]""")
private val Invocation = Regex(
    """(?im)(?:^|&&|;|\s-l?c\s+['"]?)\s*(?:\w+=\S+\s+)*(?:[\w./:\\-]*[/\\])?""" +
        """(gradlew?(?:\.bat)?|kotlinc|javac|npm|pnpm|yarn|npx|tsc)\b([^;&|\r\n]*)""",
)
private val GradleTask = Regex(
    """(?:^|\s):?((?:[\w.-]+:)*)(compile\w*|assemble\w*|build|check|test|jvmTest|createDistributable|run)\b""",
)
private val NoBuild = Regex("""(?:^|\s)(?:--dry-run|-m|--?version|-v|--help|-h)\b""")
private val NodeBuild = Regex("""^\s*(?:run\s+)?(build|typecheck|tsc)\b""")
private val Diagnostic = Regex(
    """(?i)^(?:e:\s+.+?\.kts?(?::\d+|:\s*\(\d+)|.+?\.(?:java|kts?):\d+(?::\d+)?:\s*(?:error|ошибка):""" +
        """|.+?\.[jt]sx?(?:\(\d+,\d+\)|:\d+:\d+):?\s*(?:error\s+)?TS\d+:)""",
)
private val Successful = Regex("""(?m)^\s*BUILD SUCCESSFUL\b""")
private val Failed = Regex("""(?m)^\s*BUILD FAILED\b""")

/** Passive observation of execution and evaluation tooling in one repeat. Never runs a build. */
internal class CompilationEvidence {

    enum class Verdict { Unknown, Failed, Passed }

    private val seen = mutableSetOf<String>()
    private val failures = linkedMapOf<String, String>()

    var verdict = Verdict.Unknown
        private set

    val diagnostic: String? get() = failures.values.lastOrNull()

    fun observe(state: SessionState) {
        state.messages.items.filterIsInstance<ToolCall>().forEach { tool ->
            if (tool.status == ToolCallStatus.COMPLETED || tool.status == ToolCallStatus.FAILED) {
                accept(tool)
            }
        }
    }

    private fun accept(tool: ToolCall) {
        val target = tool.buildTarget() ?: return
        val key = "${tool.id}:${tool.status}:$target:${tool.output.hashCode()}"
        if (key !in seen) {
            val output = tool.transcript()
            val error = output.lineSequence().map { it.trim() }.firstOrNull { Diagnostic.containsMatchIn(it) }
            when {
                error != null && !tool.succeeded(output) -> {
                    failures[target] = error.redactSecrets().take(DiagnosticLimit)
                }
                tool.succeeded(output) -> {
                    failures.remove(target)
                    if (target == "gradle:") failures.keys.removeAll { it.startsWith("gradle:") }
                }
                else -> return
            }
            seen.add(key)
            verdict = if (failures.isEmpty()) Verdict.Passed else Verdict.Failed
        }
    }
}

private fun ToolCall.buildTarget(): String? {
    val executable = kind == null || kind == ToolCallKind.EXECUTE || kind == ToolCallKind.OTHER
    val source = command?.takeIf { it.isNotBlank() } ?: title
    val invocation = if (executable) Invocation.find(source) else null
    if (invocation == null || NoBuild.containsMatchIn(invocation.groupValues[2])) return null
    val args = invocation.groupValues[2]
    return when (invocation.groupValues[1].lowercase()) {
        "gradlew", "gradle", "gradlew.bat" -> GradleTask.find(args)?.let {
            "gradle:" + it.groupValues[1].trimEnd(':')
        }
        "npm", "pnpm", "yarn", "npx" -> NodeBuild.find(args)?.let { "typescript" }
        "tsc" -> "typescript"
        else -> invocation.groupValues[1]
    }
}

private fun ToolCall.transcript(): String = output.joinToString("\n") { part ->
    when (part) {
        is ToolOutput.Command -> part.stdout + "\n" + part.stderr
        is ToolOutput.Content -> (part.value as? SessionContent.Text)?.text.orEmpty()
        else -> ""
    }
}.replace(Ansi, "")

private fun ToolCall.succeeded(text: String): Boolean {
    val exit = output.filterIsInstance<ToolOutput.Command>().lastOrNull()?.exitCode
    val confirmed = exit == 0 || exit == null && Successful.containsMatchIn(text)
    return status == ToolCallStatus.COMPLETED && confirmed && !Failed.containsMatchIn(text)
}

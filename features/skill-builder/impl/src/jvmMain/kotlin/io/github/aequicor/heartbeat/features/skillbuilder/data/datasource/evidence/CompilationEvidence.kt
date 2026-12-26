package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.evidence

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.compilerDiagnostic

private val Ansi = Regex("""\x1B\[[0-?]*[ -/]*[@-~]""")
private val Invocation = Regex(
    """(?im)(?:^|&&|;|\s-l?c\s+['"]?)\s*(?:\w+=\S+\s+)*(?:[\w./:\\-]*[/\\])?""" +
        """(gradlew?(?:\.bat)?|kotlinc|javac|npm|pnpm|yarn|npx|tsc)\b([^;&|\r\n]*)""",
)
private val GradleTask = Regex(
    """(?:^|\s):?((?:[\w.-]+:)*)(compile\w*|assemble\w*|build|check|test|jvmTest|createDistributable|run)\b""",
)
private const val CompilePath = """(?:[\w.-]+:)*compile\w*"""
private val FailedCompile = Regex(
    """(?m)^[ \t]*(?:> Task :($CompilePath) FAILED\b|Execution failed for task ':($CompilePath)')""",
)
private val CompileResult = Regex(
    """(?m)^[ \t]*> Task :($CompilePath)(?: (UP-TO-DATE|FROM-CACHE|SKIPPED|NO-SOURCE))?[ \t]*$""",
)
private val ExcludedTask = Regex("""(?:^|\s)(?:-x|--exclude-task)(?:\s|=)""")
private val NoBuild = Regex("""(?:^|\s)(?:--dry-run|-m|--?version|-v|--help|-h)\b""")
private val NodeBuild = Regex("""^\s*(?:run\s+)?(build|typecheck|tsc)\b""")
private val Successful = Regex("""(?m)^\s*BUILD SUCCESSFUL\b""")
private val Failed = Regex("""(?m)^\s*BUILD FAILED\b""")

/** Passive observation of execution and evaluation tooling in one repeat. Never runs a build. */
internal class CompilationEvidence {

    enum class Verdict { Unknown, Failed, Passed }

    private data class Failure(val diagnostic: String, val requested: String)

    private val seen = mutableSetOf<String>()
    private val failures = linkedMapOf<String, Failure>()

    var verdict = Verdict.Unknown
        private set

    val diagnostic: String? get() = failures.values.lastOrNull()?.diagnostic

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
            if (tool.succeeded(output)) {
                resolve(target, output, tool.command?.takeIf { it.isNotBlank() } ?: tool.title)
            } else {
                // A test or assembly can fail in another module's compiler. Keep the task and its caller.
                val task = if (target.startsWith("gradle:")) output.failedCompileTask() else null
                val error = output.compilerDiagnostic() ?: task?.let { failures[it]?.diagnostic } ?: return
                failures[task ?: target] = Failure(error, target)
            }
            seen.add(key)
            verdict = if (failures.isEmpty()) Verdict.Passed else Verdict.Failed
        }
    }

    private fun resolve(target: String, output: String, command: String) {
        if (!target.startsWith("gradle:")) {
            failures.remove(target)
            return
        }
        val results = CompileResult.findAll(output).associate { "gradle:" + it.groupValues[1] to it.groupValues[2] }
        val excluded = ExcludedTask.containsMatchIn(command)
        failures.entries.removeAll { (task, failure) ->
            when (results[task]) {
                "SKIPPED", "NO-SOURCE" -> false
                // Abbreviated output may only say BUILD SUCCESSFUL. Require the same task or a proven retry.
                null -> !excluded && (task == target || failure.requested == target ||
                    target == "gradle:build" && task.startsWith("gradle:"))
                else -> true
            }
        }
    }
}

private fun String.failedCompileTask(): String? {
    val match = FailedCompile.find(this) ?: return null
    return "gradle:" + match.groupValues[1].ifEmpty { match.groupValues[2] }
}

private fun ToolCall.buildTarget(): String? {
    val executable = kind == null || kind == ToolCallKind.EXECUTE || kind == ToolCallKind.OTHER
    val source = command?.takeIf { it.isNotBlank() } ?: title
    val invocation = if (executable) Invocation.find(source) else null
    if (invocation == null || NoBuild.containsMatchIn(invocation.groupValues[2])) return null
    val args = invocation.groupValues[2]
    return when (invocation.groupValues[1].lowercase()) {
        "gradlew", "gradle", "gradlew.bat" -> GradleTask.find(args)?.let {
            "gradle:" + it.groupValues[1] + it.groupValues[2]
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

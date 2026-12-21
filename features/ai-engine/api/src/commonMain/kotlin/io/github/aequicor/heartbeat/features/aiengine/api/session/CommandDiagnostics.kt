package io.github.aequicor.heartbeat.features.aiengine.api.session

/** A bounded set of diagnostics suitable for a command receipt. Raw output stays with the engine. */
public data class CommandDiagnostics(
    val exitCode: Int?,
    val messages: List<String>,
    val warning: Boolean,
    val interrupted: Boolean,
    val interruptSent: Boolean,
) {

    internal companion object {

        fun sanitize(line: String): String {
            val text = line.replace(Ansi, "").filterNot { it.isHiddenControl() }
            val hidden = Sensitive.containsMatchIn(text) || Environment.containsMatchIn(text)
            return if (hidden) Hidden else text.replace(Home, "~")
        }

        private fun Char.isHiddenControl(): Boolean {
            val control = this != '\n' && this != '\t' && isISOControl()
            return control || category == CharCategory.FORMAT
        }

        fun collect(tool: SessionTimelineItem.ToolCall): CommandDiagnostics {
            val command = tool.output.filterIsInstance<ToolOutput.Command>().lastOrNull()
            val terminal = tool.kind == ToolCallKind.EXECUTE || command != null
            val failed = tool.status == ToolCallStatus.FAILED
            if (!terminal && !failed) return CommandDiagnostics(null, listOf(), false, false, false)
            val lines = tool.outputLines().toList()
            val code = command?.exitCode ?: lines.reportedExit()
            val interruptSent = command?.stdout?.lineSequence()?.any { it == "\u0003" } == true
            val interrupted = tool.status == ToolCallStatus.CANCELLED && interruptSent
            val cause = lines.firstOrNull { ShellError.containsMatchIn(it) || GradleCause.containsMatchIn(it) }
            val failure = lines.lastOrNull { GradleFailed.containsMatchIn(it) }
            val priority = listOfNotNull(failure, cause)
            val warning = tool.status == ToolCallStatus.COMPLETED && hasFailure(priority, code)
            return CommandDiagnostics(code, lines.diagnostics(priority, failed), warning, interrupted, interruptSent)
        }

        private fun List<String>.reportedExit(): Int? = firstNotNullOfOrNull {
            Exit.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull()
        }

        private fun hasFailure(diagnostics: List<String>, code: Int?): Boolean =
            diagnostics.isNotEmpty() || (code ?: 0) != 0

        /** The collapsed failure row shows the last line. Keep the specific cause after the build summary. */
        private fun List<String>.diagnostics(priority: List<String>, failed: Boolean): List<String> {
            val other = asSequence().filter { Summary.containsMatchIn(it) || failed && Failure.containsMatchIn(it) }
                .filterNot { it in priority }.distinct().take(OutputLimit - priority.size)
            return (other + priority).map { it.boundedDiagnostic() }.toList()
        }

        private fun SessionTimelineItem.ToolCall.outputLines(): Sequence<String> = sequence {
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
        }.flatMap { it.diagnosticLines() }
            .filter { it.length <= LineWindow }.map { sanitize(it).trim() }.filter { it.isNotBlank() }

        /** Keep the initial diagnostic and final summary without treating a partial line as a diagnostic. */
        private fun String.diagnosticLines(): Sequence<String> = if (length <= OutputWindow * 2) {
            lineSequence()
        } else {
            take(OutputWindow).substringBeforeLast('\n', "").lineSequence() +
                takeLast(OutputWindow).lineSequence().drop(1)
        }

        private fun String.boundedDiagnostic(): String =
            if (length > DiagnosticLength) take(DiagnosticLength - 1) + "…" else this
    }
}

/** Sanitize one line before truncating it so that a cut credential cannot bypass redaction. */
public fun String.safeCommandLine(): String = CommandDiagnostics.sanitize(this)

/** Only return recognized diagnostic lines. An interrupt request alone does not confirm cancellation. */
public fun SessionTimelineItem.ToolCall.commandDiagnostics(): CommandDiagnostics = CommandDiagnostics.collect(this)

private const val OutputWindow = 8192
private const val OutputLimit = 4
private const val DiagnosticLength = 190
private const val LineWindow = 512
private val Exit = Regex(
    """^\[?(?:process exited with code|exit code|код выхода):?\s*(-?\d+)\]?$""",
    RegexOption.IGNORE_CASE,
)
private val Summary = Regex(
    """^(?:BUILD (?:SUCCESSFUL|FAILED)\b|FAILURE: Build failed\b|[0-9]+ tests? (?:completed|passed|failed)\b|""" +
        """Tests?:\s+\d+|Test Suites:\s+\d+|Tests run:\s+\d+|(?:e|error|fatal|ошибка):\s+|""" +
        """\S+\.(?:kt|kts|java|tsx?|jsx?):\d+.*(?:error|ошибка)|>\s+Task .* FAILED$|Task not found$)""",
    RegexOption.IGNORE_CASE,
)
private val Failure = Regex(
    """(?:^|[^\p{L}\p{N}_])(?:permission denied|no such file or directory|command not found|access denied|""" +
        """operation not permitted|timed out|AccessDeniedException|CommandNotFoundException|""" +
        """UnauthorizedAccessException|DirUnauthorizedAccessError|PermissionDenied|""" +
        """Error loading java\.security file|app runtime provisioning service is unavailable|""" +
        """не распознано как имя|недостаточно прав|отказано в доступе|файл не найден)""",
    RegexOption.IGNORE_CASE,
)
// A PowerShell sequence can finish with code 0 after an earlier command failed. Only recognise
// diagnostic lines, not bare mentions of error names in a source file or a help message.
private val ShellError = Regex(
    """^(?:\+?\s*FullyQualifiedErrorId\s*:\s*(?:CommandNotFoundException|DirUnauthorizedAccessError|""" +
        """UnauthorizedAccessException|PermissionDenied)\b|(?:(?:&|[\w.\\/-]+)\s*:|\|)\s*""" +
        """(?:(?:Имя|Термин|Команда) .+ не распознан[оа]? (?:как имя|в качестве имени)|""" +
        """The term .+ is not recognized as (?:a |the )?name|Отказано в доступе по пути|Access to .+ is denied)|""" +
        """(?:[\w./-]+:\s+){1,3}command not found$)""",
    RegexOption.IGNORE_CASE,
)
private val GradleCause = Regex(
    """^(?:Cannot locate tasks that match |Task '[^']+' not found in |Execution failed for task |""" +
        """> Build cancelled while executing task )""",
    RegexOption.IGNORE_CASE,
)
private val GradleFailed = Regex(
    """^(?:BUILD FAILED\b|> Task .* FAILED$|Task not found$)""",
    RegexOption.IGNORE_CASE,
)

private const val Hidden = "[скрыто]"
private val Ansi = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")
private val Environment = Regex("""\b[A-Z_][A-Z0-9_]*=\S+""")
private const val CredentialPrefix = """(?:sk-|gh[pours]_|github_pat_|xox[baprs]-|AKIA)"""
private val Sensitive = Regex(
    """$CredentialPrefix[\w-]{16,}|\b$CredentialPrefix[\w-]+|(?:password|passwd|secret|token|api[_-]?key|""" +
        """authorization|cookie|credential|bearer|private[_ -]?key|session[_-]?id|signature)\b|""" +
        """(?:--(?:auth|user|key)|-u)\s+\S+|(?:\.ssh|\.netrc|\.npmrc|\.env|id_rsa|id_ed25519)\b|""" +
        """\w+://\S*[@?]|\b[\w+-]{48,}={0,2}|-----BEGIN [A-Z ]*PRIVATE KEY-----|""" +
        """[$]env:\w+\s*=|\b(?:export|setx?)\s+["']?\w+\s*[=\s]""",
    RegexOption.IGNORE_CASE,
)
private val Home = Regex("""(?:/Users/|/home/|[A-Za-z]:[/\\]Users[/\\])[^/\\\s]+""")

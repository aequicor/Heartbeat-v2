package io.github.aequicor.heartbeat.features.skillbuilder.domain.util

private const val MaxDiagnostics = 3
private const val DiagnosticLimit = 360
private val Ansi = Regex("""\x1B\[[0-?]*[ -/]*[@-~]""")
private val Diagnostic = Regex(
    """(?i)^(?:e:\s+.+?\.kts?(?::\d+|:\s*\(\d+)|.+?\.(?:java|kts?):\d+(?::\d+)?:\s*(?:error|ошибка):""" +
        """|.+?\.[jt]sx?(?:\(\d+,\d+\)|:\d+:\d+):?\s*(?:error\s+)?TS\d+:|error TS\d+:)""",
)
private val CompilerSummary = Regex(
    """(?i)^(?:>\s*)?(?:Kotlin compiler: [A-Z_]+|Compilation error\. See log for more details""" +
        """|Compilation failed; see the compiler (?:error )?output(?: below)?(?: for details)?)\.?$""",
)

/** A failed test, a failed compile task or BUILD FAILED alone do not prove a compiler error. */
internal fun String.compilerDiagnostic(): String? {
    val lines = replace(Ansi, "").lineSequence().map(String::trim)
    val diagnostic = lines.firstOrNull(Diagnostic::containsMatchIn) ?: lines.firstOrNull(CompilerSummary::matches)
    return diagnostic?.redactSecrets()?.take(DiagnosticLimit)
}

/** Keep the compiler's evidence across both the process log limit and the smaller durable checkpoint. */
internal fun String.diagnosticExcerpt(limit: Int): String {
    if (length <= limit) return this
    val tail = takeLast(limit)
    val errors = lineSequence().mapNotNull { it.compilerDiagnostic() }.distinct().take(MaxDiagnostics)
        .toList()
    return if (errors.all { it in tail }) tail else {
        val prefix = errors.joinToString("\n").take(limit - 1)
        prefix + "\n" + takeLast(limit - prefix.length - 1)
    }
}

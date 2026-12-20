package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets

private const val TitleLength = 120
private const val CommandLength = 320
private const val PathLength = 180
private const val Hidden = "[скрыто]"

private val Escape = Regex("""\x1B\[[0-?]*[ -/]*[@-~]|[\p{Cc}&&[^\n\t]]|\p{Cf}""")
private val Sensitive = Regex(
    """(?i)\b(?:sk-|gh[pours]_|github_pat_|xox[baprs]-|AKIA)[\w-]+|(?:password|passwd|secret|token|api[_-]?key|""" +
        """authorization|cookie|credential|bearer|private[_ -]?key|session[_-]?id|signature)\b|""" +
        """(?:--(?:auth|user|key)|-u)\s+\S+|(?:\.ssh|\.netrc|\.npmrc|\.env|id_rsa|id_ed25519)\b|""" +
        """\w+://\S*[@?]|\b[\w+-]{48,}={0,2}|(?-i:\b[A-Z_][A-Z0-9_]*=\S+)""",
)
private val Home = Regex("""(?:/Users/|/home/|[A-Za-z]:[/\\]Users[/\\])[^/\\\s]+""")
private val Shell = Regex("""^(?:\S*/)?(?:ba|z|fi)?sh\s+-[a-z]*c\s+""")
// Drop complete PowerShell environment assignments only. Never display their values, even for JVM flags.
private val BuildEnvironment = Regex(
    """(?i)^\s*\x24env:(?:JAVA_HOME|JDK_HOME|GRADLE_USER_HOME|ANDROID_HOME|ANDROID_USER_HOME|""" +
        """ANDROID_SDK_ROOT|JAVA_TOOL_OPTIONS|JDK_JAVA_OPTIONS|GRADLE_OPTS|PATH)\s*=\s*""" +
        """(?:'[^'\r\n]*'|"[^"\x60\x24\r\n]*"|[\p{L}\p{N}_.:/\\-]+)\s*;\s*""",
)
private val Payload = Regex("""(?:^|[;&|]\s*)(?:echo|printf|eval|(?:python\w*|node|ruby|perl)\s+-[ce])\s+""")
private val Structured = Regex("""(?m)(?:\{|\[|^\s*[`~])""")

internal fun String.activityMessage(phase: String, reasoning: Boolean): String {
    val visible = when {
        phase == AssistantPhase -> if (reasoning) "" else assistantMessagePreview()
        phase == "Исполнение" || phase == "Оценка" || reasoning -> this
        else -> take(Structured.find(this)?.range?.first ?: length)
    }
    if (visible.contains("-----BEGIN") || containsSecrets(visible)) return Hidden
    return visible.lineSequence().map { it.safeLine() }.joinToString("\n").trim()
}

internal fun String.activityTitle(): String = lineSequence().first().safeLine().bounded(TitleLength)

internal fun String.activityCommand(directory: String): String {
    var command = trim().replace(Shell, "").removeSurrounding("'").removeSurrounding("\"")
    while (true) {
        val assignment = BuildEnvironment.find(command) ?: break
        command = command.substring(assignment.range.last + 1)
    }
    if (command.isBlank() && isNotBlank()) return "Настройка окружения"
    val text = command.lineSequence().first().substringBefore("<<").trim()
    val preview = Payload.find(text)?.let { text.take(it.range.last + 1) + "…" } ?: text
    return preview.replace("$directory/", "").safeLine().bounded(CommandLength)
}

internal fun String.activityPath(directory: String): String? {
    val path = trim().replace('\\', '/').removePrefix(directory.replace('\\', '/') + "/").removePrefix("./")
    val outside = path.startsWith('/') || path.contains(":/") || path.contains("../")
    val relative = (if (outside) path.substringAfterLast('/') else path).safeLine()
    return relative.takeIf { it.isNotBlank() && it != Hidden && it != "." }?.takeLast(PathLength)
}

internal fun String.safeLine(): String {
    val text = replace(Escape, "")
    return if (containsSecrets(text) || Sensitive.containsMatchIn(text)) Hidden else text.replace(Home, "~")
}

internal fun String.bounded(limit: Int): String = if (length > limit) take(limit - 1) + "…" else this

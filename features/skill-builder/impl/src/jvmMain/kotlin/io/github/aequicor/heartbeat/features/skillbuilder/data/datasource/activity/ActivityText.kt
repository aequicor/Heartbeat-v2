package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.safeCommandLine
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets

private const val TitleLength = 120
private const val CommandLength = 320
private const val PathLength = 180
private const val ThoughtLength = 240
private const val Hidden = "[скрыто]"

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
        phase == AssistantPhase -> if (reasoning) lastThought() else assistantMessagePreview()
        phase == SubagentPhase -> if (reasoning) lastThought() else this
        phase == "Критерии" || phase == "Исполнение" || phase == "Оценка" || reasoning -> this
        else -> take(Structured.find(this)?.range?.first ?: length)
    }
    if (visible.contains("-----BEGIN") || containsSecrets(visible)) return Hidden
    return visible.lineSequence().map { it.safeCommandLine() }.joinToString("\n").trim()
}

/** The line a dialog agent is writing now: the latest thought, the end of a long one rather than its start. */
private fun String.lastThought(): String {
    val last = lineSequence().map(String::trim).lastOrNull(String::isNotEmpty) ?: return ""
    return if (last.length > ThoughtLength) "…" + last.takeLast(ThoughtLength).trim() else last
}

internal fun String.activityTitle(): String = lineSequence().first().safeCommandLine().bounded(TitleLength)

internal fun String.shellCommand(): String = trim().replace(Shell, "").removeSurrounding("'").removeSurrounding("\"")

internal fun String.activityCommand(directory: String): String {
    var command = shellCommand()
    while (true) {
        val assignment = BuildEnvironment.find(command) ?: break
        command = command.substring(assignment.range.last + 1)
    }
    if (command.isBlank() && isNotBlank()) return "Настройка окружения"
    val text = command.lineSequence().first().substringBefore("<<").trim()
    val preview = Payload.find(text)?.let { text.take(it.range.last + 1) + "…" } ?: text
    return preview.replace("$directory/", "").safeCommandLine().bounded(CommandLength)
}

internal fun String.activityPath(directory: String): String? {
    val path = trim().replace('\\', '/').removePrefix(directory.replace('\\', '/') + "/").removePrefix("./")
    val outside = path.startsWith('/') || path.contains(":/") || path.contains("../")
    val relative = (if (outside) path.substringAfterLast('/') else path).safeCommandLine()
    return relative.takeIf { it.isNotBlank() && it != Hidden && it != "." }?.takeLast(PathLength)
}

internal fun String.bounded(limit: Int): String = if (length > limit) take(limit - 1) + "…" else this

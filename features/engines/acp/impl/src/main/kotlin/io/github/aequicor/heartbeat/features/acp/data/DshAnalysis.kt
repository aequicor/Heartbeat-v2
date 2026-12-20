package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE

// Shipped DSH ACP uses dsh-base plus dsh-acp-app. Keep the registry and model loop, remove their
// tool providers. ACP-supplied MCP servers must also be omitted by the session creator.
private val analysisPatch = listOf(
    "tool-bash", "tool-pwsh", "tool-jobs",
    "tool-fs", "tool-fs-search", "tool-skill", "agent-instructions",
    "tool-agent-team", "tool-subagent", "tool-subagent-control", "tool-subagent-fork",
    "subagent-spawn-in-process", "subagent-fork-in-process",
    "tool-workflow", "tool-todo", "tool-goal", "tool-web", "plan-mode", "mcp-resources",
    "tool-plugin-manager", "tool-registry-ptc",
    // Optional terminal bundles and persistent shell providers. DSH ignores unmatched row IDs.
    "optional-persistent-terminals", "optional-tool-terminal", "persistent-bash", "persistent-pwsh",
    "terminal-bash", "terminal-pwsh", "tool-exec-host",
).joinToString(separator = "\n", postfix = "\n") { "- id: $it\n  disabled: true" }

/**
 * Add an invocation-only overlay after previously supplied patches. The caller owns the private
 * directory and keeps the file until this ACP process exits. Never edit the user's DSH profile.
 */
internal fun AcpProviderFactory.Launch.forDshAnalysis(directory: Path): AcpProviderFactory.Launch {
    val offset = command.patchPosition()
    require(Files.isDirectory(directory, NOFOLLOW_LINKS)) { "Нужна временная папка агента эксперимента." }
    val patch = Files.createTempFile(directory.toRealPath(), "heartbeat-analysis-", ".yml")
    Files.writeString(patch, analysisPatch, WRITE, NOFOLLOW_LINKS)
    val arguments = command.take(offset) + listOf("--patch", patch.toString()) + command.drop(offset)
    return copy(command = arguments)
}

// DSH expands the positional "acp" shorthand before parsing its flags. After the first unrecognised
// argument (including "--") the launcher forwards everything to the app without processing --patch.
private fun List<String>.patchPosition(): Int {
    var index = 1
    var hasProfile = getOrNull(index) == "acp"
    if (hasProfile) index++
    while (index < size) {
        val option = this[index].substringBefore('=')
        if (option != "--patch" && option != "--profile") break
        val inline = this[index].substringAfter('=', missingDelimiterValue = "")
        val value = if ('=' in this[index]) inline else getOrNull(++index)
        require(!value.isNullOrBlank()) { "Проверьте аргументы запуска DeepSeek Harness." }
        if (option == "--profile") {
            require(!hasProfile && value == "acp") { "Для анализа нужен профиль acp DeepSeek Harness." }
            hasProfile = true
        }
        index++
    }
    require(hasProfile) { "Для анализа нужен профиль acp DeepSeek Harness." }
    return index
}

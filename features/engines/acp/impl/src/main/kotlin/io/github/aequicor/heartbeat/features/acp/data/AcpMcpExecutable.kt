package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails.Prefix
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import io.github.aequicor.heartbeat.features.mcp.api.McpExecutableUnavailableException
import java.nio.file.Files
import java.nio.file.Path

internal fun resolveMcpServer(
    server: McpDelegatedServerSource.Server,
    agentEnvironment: Map<String, String>,
    directory: Path,
    windows: Boolean = System.getProperty("os.name").startsWith("Windows", ignoreCase = true),
): McpDelegatedServerSource.Server {
    if (server.prefix == Prefix.Executable) {
        val path = Path.of(server.executable)
        if (!path.isAbsolute || !Files.isRegularFile(path) || (!windows && !Files.isExecutable(path))) {
            throw McpExecutableUnavailableException(server.executable)
        }
        return server
    }
    val name = when (server.prefix) {
        Prefix.Npx, Prefix.NpxYes -> "npx"
        Prefix.Uvx -> "uvx"
        Prefix.JavaJar -> "java"
        Prefix.DockerRun -> "docker"
        Prefix.Executable -> error("Already handled")
    }
    val environment = mergeAcpEnvironment(agentEnvironment, server.environment, windows)
    val path = environment.entries.firstOrNull { it.key.equals("PATH", ignoreCase = windows) }?.value
    val directories = path?.split(if (windows) ';' else ':').orEmpty().map { entry ->
        val value = if (windows) entry.trim().trim('"') else entry
        if (value.isEmpty()) directory else directory.resolve(value)
    }
    fun find(command: String, suffixes: List<String>): Path? = directories.firstNotNullOfOrNull { dir ->
        suffixes.firstNotNullOfOrNull { suffix ->
            val candidate = dir.resolve(command + suffix).toAbsolutePath().normalize()
            candidate.takeIf { Files.isRegularFile(it) && (windows || Files.isExecutable(it)) }
        }
    }
    val suffixes = if (!windows) listOf("") else if (name == "npx") listOf(".exe", ".com", ".cmd", ".bat")
    else listOf(".exe", ".com")
    val executable = if (server.executable.isNotEmpty()) {
        Path.of(server.executable).takeIf { it.isAbsolute && Files.isRegularFile(it) && (windows || Files.isExecutable(it)) }
    } else find(name, suffixes)
    if (executable != null) {
        if (windows && executable.fileName.toString().substringAfterLast('.').lowercase() in setOf("cmd", "bat")) {
            val cli = executable.parent.resolve("node_modules/npm/bin/npx-cli.js")
            val node = executable.parent.resolve("node.exe").takeIf(Files::isRegularFile) ?: find("node", listOf(".exe"))
            if (Files.isRegularFile(cli) && node != null) {
                return McpDelegatedServerSource.Server(server.id, node.toString(), listOf(cli.toString()) + server.arguments, server.environment, name = server.name)
            }
        } else {
            return McpDelegatedServerSource.Server(server.id, executable.toString(), server.arguments, server.environment, name = server.name)
        }
    }
    throw McpExecutableUnavailableException(name)
}

internal fun mergeAcpEnvironment(
    inherited: Map<String, String>,
    overrides: Map<String, String>,
    windows: Boolean,
): Map<String, String> {
    val result = inherited.toMutableMap()
    for ((key, value) in overrides) {
        val existing = if (windows) result.keys.firstOrNull { it.equals(key, ignoreCase = true) } else null
        result[existing ?: key] = value
    }
    return result
}

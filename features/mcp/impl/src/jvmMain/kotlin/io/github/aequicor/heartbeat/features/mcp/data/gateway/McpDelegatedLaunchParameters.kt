package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails.Prefix
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object McpDelegatedLaunchParameters {

    fun encode(details: McpDelegatedLaunchDetails): String = buildJsonObject {
        if (details.executable.isNotEmpty()) put("executable", details.executable)
        put("prefix", details.prefix.name)
        put("target", details.target)
        put("arguments", array(details.arguments))
        put("engineIds", array(details.engineIds.sorted()))
        put("environmentNames", array(details.environmentNames))
    }.toString()

    fun decode(value: String): McpDelegatedLaunchDetails? {
        val json = Json.parseToJsonElement(value) as? JsonObject ?: return null
        val prefix = Prefix.entries.firstOrNull { it.name == json.text("prefix") } ?: return null
        return McpDelegatedLaunchDetails(
            json.text("executable").orEmpty(), prefix, json.text("target") ?: return null,
            json.strings("arguments") ?: return null,
            json.strings("engineIds")?.toSet() ?: return null,
            json.strings("environmentNames") ?: return null,
        ).takeIf(::valid)
    }

    fun valid(details: McpDelegatedLaunchDetails): Boolean {
        if (details.prefix != Prefix.Executable) {
            if ((details.executable.isNotEmpty() && !validExecutable(details.executable, details.prefix)) || details.target.isBlank() ||
                details.target.trimStart().startsWith('-') || details.target.any(Char::isISOControl)
            ) return false
            return validCommon(details)
        }
        if (!validExecutable(details.executable, details.prefix) || details.target.isNotEmpty()) return false
        return validCommon(details)
    }

    private fun validExecutable(executable: String, prefix: Prefix): Boolean {
        val isWindows = executable.length > 3 && executable[0].isAsciiLetter() && executable[1] == ':' &&
            (executable[2] == '\\' || executable[2] == '/')
        val isPosix = executable.startsWith("/") && !executable.startsWith("//")
        if ((!isWindows && !isPosix) || executable.any(Char::isISOControl)) return false
        val path = if (isWindows) executable.substring(2).replace('\\', '/') else executable
        if (isWindows && path.any { it in ":<>|\"?*" }) return false
        val parts = path.split('/')
        val file = parts.last()
        if (file.isBlank() || parts.any { it == "." || it == ".." }) return false
        if (isWindows && parts.any { it.endsWith(' ') || it.endsWith('.') }) return false
        val lower = file.lowercase()
        val npmShim = prefix in setOf(Prefix.Npx, Prefix.NpxYes) && lower in setOf("npx.cmd", "npx.bat")
        if ((isWindows && !lower.endsWith(".exe") && !npmShim) ||
            (!npmShim && (lower.endsWith(".bat") || lower.endsWith(".cmd"))) || lower.endsWith(".ps1") || lower in interpreters
        ) return false
        return true
    }

    private fun validCommon(details: McpDelegatedLaunchDetails): Boolean {
        return details.arguments.none { '\u0000' in it } &&
            details.engineIds.isNotEmpty() && details.engineIds.none { it.isBlank() || it.any(Char::isISOControl) } &&
            details.environmentNames.all(environmentName::matches) &&
            details.environmentNames.map(String::uppercase).distinct().size == details.environmentNames.size
    }

    fun slot(name: String): String = "agent.env.$name"

    private val environmentName = Regex("[A-Za-z_][A-Za-z0-9_]*")
    private val interpreters = setOf("cmd.exe", "powershell.exe", "pwsh.exe", "bash", "sh", "zsh", "fish", "bash.exe", "sh.exe")

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private fun array(values: List<String>): JsonArray = JsonArray(values.map(::JsonPrimitive))

    private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.strings(name: String): List<String>? = (get(name) as? JsonArray)?.map { element ->
        (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    }
}

package io.github.aequicor.heartbeat.features.aiengine.api.session

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall

private const val MaxSearchLinks = 12
private val SearchTitle = Regex("""(?i)^(?:web search:|search(?:ed)? for|searching for|search:)\s+(.+)$""")
private val Generic = setOf("bash", "shell", "powershell", "pwsh", "execute", "run command", "terminal")

/** Some providers send the command in the title when rawInput is missing. */
public fun ToolCall.chatCommand(): String? {
    val fallback = title.takeIf { kind == ToolCallKind.EXECUTE && it.lowercase() !in Generic && !it.startsWith("mcp.") }
    return (command?.takeIf(String::isNotBlank) ?: fallback)?.maskCommandSecrets()
}

public fun ToolCall.chatSearchQuery(): String? {
    val query = searchPattern ?: SearchTitle.matchEntire(title)?.groupValues?.get(1)
        ?.substringBefore("' in ")?.trim('\'', '"')
    return query?.takeIf(String::isNotBlank)?.maskCommandSecrets()
}

/** Only public resource links are included. Do not copy raw MCP payloads into history. */
public fun ToolCall.chatSearchLinks(): List<String> = output.asSequence()
    .mapNotNull { ((it as? ToolOutput.Content)?.value as? SessionContent.Resource)?.uri }
    .filter { it.startsWith("https://") || it.startsWith("http://") }
    .map { it.substringBefore('?').substringBefore('#').maskCommandSecrets() }
    .distinct().take(MaxSearchLinks).toList()

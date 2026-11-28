package io.github.aequicor.heartbeat.features.mcp.api

public class McpToolConfirmation(
    public val id: String,
    public val projectId: String,
    public val connectionName: String,
    public val toolName: String,
    public val arguments: String,
)

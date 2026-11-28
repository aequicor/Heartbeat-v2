package io.github.aequicor.heartbeat.features.mcp.data.exception

internal class McpConfigurationLockException(cause: Exception) :
    Exception("Could not lock MCP configuration storage", cause)

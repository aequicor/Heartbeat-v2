package io.github.aequicor.heartbeat.features.mcp.data.exception

internal class McpDatabaseException(cause: Exception) : Exception("MCP configuration database operation failed", cause)

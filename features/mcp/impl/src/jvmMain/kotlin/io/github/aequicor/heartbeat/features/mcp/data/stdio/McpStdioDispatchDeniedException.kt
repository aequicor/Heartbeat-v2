package io.github.aequicor.heartbeat.features.mcp.data.stdio

import java.io.IOException

internal class McpStdioDispatchDeniedException : IOException("MCP stdio dispatch is no longer permitted")

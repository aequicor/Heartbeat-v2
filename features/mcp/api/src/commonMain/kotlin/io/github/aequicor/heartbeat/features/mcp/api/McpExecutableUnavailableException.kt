package io.github.aequicor.heartbeat.features.mcp.api

public class McpExecutableUnavailableException(public val command: String) :
    IllegalStateException("Команда $command для MCP-подключения не найдена в окружении агента")

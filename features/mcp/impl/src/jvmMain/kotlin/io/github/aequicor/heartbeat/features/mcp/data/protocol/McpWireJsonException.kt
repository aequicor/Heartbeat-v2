package io.github.aequicor.heartbeat.features.mcp.data.protocol

import java.io.IOException

internal sealed class McpWireJsonException(message: String) : IOException(message) {

    class InvalidMessage : McpWireJsonException("Invalid MCP message")

    class LimitExceeded : McpWireJsonException("MCP message limit exceeded")
}

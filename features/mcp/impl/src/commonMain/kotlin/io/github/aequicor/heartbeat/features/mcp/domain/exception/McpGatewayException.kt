package io.github.aequicor.heartbeat.features.mcp.domain.exception

internal sealed class McpGatewayException(message: String) : Exception(message) {

    class Denied : McpGatewayException("MCP tool access was denied")

    class Declined : McpGatewayException("MCP tool confirmation was declined")

    class Expired : McpGatewayException("The MCP connection has expired")

    class Transport : McpGatewayException("The MCP tool request failed")
}

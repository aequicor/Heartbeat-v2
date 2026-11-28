package io.github.aequicor.heartbeat.features.mcp.data.oauth

internal sealed class McpOAuthException(message: String) : Exception(message) {

    class InvalidMetadata : McpOAuthException("The MCP authorization metadata is invalid or unsupported")

    class CallbackUnavailable : McpOAuthException("The local MCP authorization callback could not start")

    class BrowserUnavailable : McpOAuthException("The system browser could not be opened for MCP authorization")

    class AuthorizationDenied : McpOAuthException("MCP authorization was denied")

    class TimedOut : McpOAuthException("MCP authorization expired")

    class TokenRejected : McpOAuthException("The MCP authorization server rejected the token request")

    class MetadataUnavailable : McpOAuthException("The MCP authorization metadata could not be loaded")

    class ClientRegistrationRequired : McpOAuthException("This MCP authorization server requires a registered client")
}

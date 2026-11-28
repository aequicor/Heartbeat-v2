package io.github.aequicor.heartbeat.features.mcp.data.oauth

internal class McpOAuthClientRegistration(
    val registeredClientIds: Map<String, String>,
    val clientIdMetadataDocument: String?,
)

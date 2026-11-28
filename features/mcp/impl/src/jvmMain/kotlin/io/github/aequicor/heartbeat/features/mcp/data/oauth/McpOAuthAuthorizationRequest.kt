package io.github.aequicor.heartbeat.features.mcp.data.oauth

import okhttp3.HttpUrl

internal class McpOAuthAuthorizationRequest(
    val issuer: String,
    val authorizationEndpoint: HttpUrl,
    val tokenEndpoint: HttpUrl,
    val resource: String,
    val clientId: String,
    val scope: String?,
    val requireIssuerInCallback: Boolean,
)

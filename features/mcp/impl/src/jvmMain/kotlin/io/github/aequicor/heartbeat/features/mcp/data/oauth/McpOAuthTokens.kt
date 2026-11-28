package io.github.aequicor.heartbeat.features.mcp.data.oauth

import okhttp3.HttpUrl

internal class McpOAuthTokens(
    val accessToken: String,
    val refreshToken: String?,
    val validForSeconds: Long?,
    val issuer: String,
    val resource: String,
    val clientId: String,
    val tokenEndpoint: HttpUrl,
)

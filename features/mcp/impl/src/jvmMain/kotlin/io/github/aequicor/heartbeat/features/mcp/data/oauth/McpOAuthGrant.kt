package io.github.aequicor.heartbeat.features.mcp.data.oauth

import java.util.concurrent.atomic.AtomicBoolean

internal class McpOAuthGrant(
    val code: String,
    val verifier: String,
    val redirectUri: String,
    val request: McpOAuthAuthorizationRequest,
) {

    private val exchanged = AtomicBoolean()

    fun claimForExchange(): Boolean = exchanged.compareAndSet(false, true)
}

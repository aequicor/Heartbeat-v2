package io.github.aequicor.heartbeat.features.mcp.data.oauth

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpOAuthTokenExchangeImpl(private val network: McpOAuthNetwork) : McpOAuthTokenExchange {

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun exchange(grant: McpOAuthGrant): McpOAuthTokens {
        if (!grant.claimForExchange()) throw McpOAuthException.TokenRejected()
        val authorization = grant.request
        val result = network.requestToken(
            authorization.tokenEndpoint.toString(),
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to authorization.clientId,
                "code" to grant.code,
                "code_verifier" to grant.verifier,
                "redirect_uri" to grant.redirectUri,
                "resource" to authorization.resource,
            ),
        )
        return decodeTokens(result, authorization.issuer, authorization.resource, authorization.clientId, authorization.tokenEndpoint)
    }

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun refresh(previous: McpOAuthTokens): McpOAuthTokens {
        val refreshToken = previous.refreshToken ?: throw McpOAuthException.TokenRejected()
        val result = network.requestToken(
            previous.tokenEndpoint.toString(),
            mapOf(
                "grant_type" to "refresh_token",
                "client_id" to previous.clientId,
                "refresh_token" to refreshToken,
                "resource" to previous.resource,
            ),
        )
        return decodeTokens(result, previous.issuer, previous.resource, previous.clientId, previous.tokenEndpoint)
    }

    private fun decodeTokens(
        result: JsonObject,
        issuer: String,
        resource: String,
        clientId: String,
        tokenEndpoint: okhttp3.HttpUrl,
    ): McpOAuthTokens {
        val accessToken = result.text("access_token") ?: throw McpOAuthException.TokenRejected()
        val tokenType = result.text("token_type")
        if ("error" in result || !tokenType.equals("Bearer", ignoreCase = true) ||
            accessToken.length > maxSecretBytes || !bearerToken.matches(accessToken) ||
            "resource" in result && result.text("resource") != resource
        ) throw McpOAuthException.TokenRejected()
        val refreshToken = result.text("refresh_token")
        if ("refresh_token" in result &&
            (refreshToken.isNullOrEmpty() || refreshToken.encodeToByteArray().size > maxSecretBytes)
        ) throw McpOAuthException.TokenRejected()
        val lifetime = (result["expires_in"] as? JsonPrimitive)?.longOrNull
        if ("expires_in" in result && (lifetime == null || lifetime < 0)) throw McpOAuthException.TokenRejected()
        return McpOAuthTokens(accessToken, refreshToken, lifetime, issuer, resource, clientId, tokenEndpoint)
    }

    private fun JsonObject.text(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private companion object {

        const val maxSecretBytes = 64 * 1024
        val bearerToken = Regex("[A-Za-z0-9._~+/-]+=*")
    }
}

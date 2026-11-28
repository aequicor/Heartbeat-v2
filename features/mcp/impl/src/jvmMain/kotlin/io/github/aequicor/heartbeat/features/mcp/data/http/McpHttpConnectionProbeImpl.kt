@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthAuthorizationCodeFlow
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthDiscovery
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokenExchange
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokens
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

internal class McpHttpConnectionProbeImpl(
    private val createTransport: (McpHttpDestination, Map<String, String>) -> McpHttpTransport,
    private val discovery: McpOAuthDiscovery,
    private val authorizationCodeFlow: McpOAuthAuthorizationCodeFlow,
    private val tokenExchange: McpOAuthTokenExchange,
    private val restorer: McpHttpConnectionRestorer,
    private val refresher: McpHttpAuthorizationRefresher,
    private val clock: Clock = Clock.System,
) : McpHttpConnectionProbe {

    @Throwable(McpHttpException::class, CancellationException::class)
    override suspend fun inspect(
        connectionId: String,
        expectedRevision: Long?,
        endpoint: String,
        allowLocalAddresses: Boolean,
        headers: Map<String, String>,
    ): McpHttpConnectionCheck {
        val destination = McpHttpDestination.parse(endpoint, allowLocalAddresses)
        val snapshot = headers.toMap()
        return try {
            McpHttpConnectionCheck.Ready(
                connectionId, expectedRevision, catalog(destination, snapshot), destination, snapshot, null, null,
            )
        } catch (challenge: McpHttpException.AuthorizationRequired) {
            McpHttpConnectionCheck.NeedsAuthorization(
                connectionId, expectedRevision, destination, snapshot, challenge.challenges,
            )
        }
    }

    @Throwable(
        McpHttpException::class, McpConfigurationLockException::class, McpDatabaseException::class,
        McpSecretStoreException::class, McpOAuthException::class, CancellationException::class,
    )
    override suspend fun inspectSaved(record: McpConfigurationRecord): McpHttpConnectionCheck? {
        val saved = restorer.restore(record) ?: return null
        val tokens = saved.authorization
        if (tokens == null) return checkSaved(saved, null)
        if (saved.expiresAtOrBefore(clock.now().epochSeconds)) {
            return recheckWithRefreshedAuthorization(saved)
        }
        val checked = checkSaved(saved, tokens)
        return if (checked is McpHttpConnectionCheck.NeedsAuthorization && tokens.refreshToken != null) {
            recheckWithRefreshedAuthorization(saved)
        } else {
            checked
        }
    }

    @Throwable(McpHttpException::class, McpOAuthException::class, CancellationException::class)
    override suspend fun authorize(attempt: McpHttpConnectionCheck.NeedsAuthorization): McpHttpConnectionCheck.Ready {
        val request = discovery.discover(attempt.destination.url, attempt.challenges)
        val grant = authorizationCodeFlow.authorize(request)
        val tokens = tokenExchange.exchange(grant)
        val receivedAt = clock.now().epochSeconds
        if (!oauthResourceMatches(attempt.destination, tokens.resource)) throw McpOAuthException.TokenRejected()
        val headers = attempt.headers.filterKeys { !it.equals("Authorization", ignoreCase = true) }
        val tools = catalog(attempt.destination, headers + ("Authorization" to "Bearer ${tokens.accessToken}"))
        return McpHttpConnectionCheck.Ready(
            attempt.connectionId, attempt.expectedRevision, tools, attempt.destination, headers, tokens, receivedAt,
        )
    }

    private suspend fun catalog(destination: McpHttpDestination, headers: Map<String, String>): List<McpWireTool> =
        createTransport(destination, headers).use { it.loadCatalog() }

    private suspend fun checkSaved(
        saved: McpSavedHttpConnection,
        tokens: McpOAuthTokens?,
    ): McpHttpConnectionCheck {
        val headers = if (tokens == null) saved.headers else
            saved.headers.filterKeys { !it.equals("Authorization", ignoreCase = true) } +
                ("Authorization" to "Bearer ${tokens.accessToken}")
        return try {
            McpHttpConnectionCheck.Ready(
                saved.record.id, saved.record.revision, catalog(saved.destination, headers),
                saved.destination, saved.headers, tokens, saved.receivedAtEpochSeconds,
            )
        } catch (challenge: McpHttpException.AuthorizationRequired) {
            McpHttpConnectionCheck.NeedsAuthorization(
                saved.record.id, saved.record.revision, saved.destination, saved.headers, challenge.challenges,
            )
        }
    }

    private suspend fun recheckWithRefreshedAuthorization(saved: McpSavedHttpConnection): McpHttpConnectionCheck? {
        val expired = saved.record.expiresAtEpochMillis?.let { it <= clock.now().toEpochMilliseconds() } == true
        if (saved.authorization?.refreshToken == null || !saved.record.accessEnabled || expired) return checkSaved(saved, null)
        val refreshed = refresher.refresh(saved) ?: return null
        return checkSaved(refreshed, refreshed.authorization)
    }

}

internal fun oauthResourceMatches(destination: McpHttpDestination, resource: String): Boolean {
    val url = destination.url
    val endpoint = url.toString()
    return url.isHttps && (resource == endpoint ||
        url.encodedPath == "/" && url.query == null && resource == endpoint.removeSuffix("/"))
}

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokenExchange
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

internal class McpHttpAuthorizationRefresherImpl(
    private val storage: McpConfigurationStorage,
    private val exchange: McpOAuthTokenExchange,
    private val clock: Clock = Clock.System,
) : McpHttpAuthorizationRefresher {

    @Throwable(
        McpOAuthException::class,
        McpConfigurationLockException::class,
        McpDatabaseException::class,
        McpSecretStoreException::class,
        CancellationException::class,
    )
    override suspend fun refresh(connection: McpSavedHttpConnection): McpSavedHttpConnection? {
        val previous = connection.authorization ?: throw McpOAuthException.TokenRejected()
        if (previous.refreshToken == null || !oauthResourceMatches(connection.destination, previous.resource)) {
            throw McpOAuthException.TokenRejected()
        }
        if (!accessStillEnabled(connection)) return null

        // Reserve the potentially rotating credential before the POST. Only one revision can send it.
        val reserved = storage.save(connection.record, mapOf(McpHttpCredentialSlots.refreshToken to null)) ?: return null
        if (!accessStillEnabled(connection)) return null
        val reservedRecord = connection.record.copy(revision = reserved)
        val tokens = try {
            exchange.refresh(previous)
        } catch (_: McpOAuthException.TokenRejected) {
            if (storage.find(reservedRecord.id)?.revision != reserved) return null
            return McpSavedHttpConnection(reservedRecord, connection.destination, connection.headers, null, null)
        }
        val receivedAt = clock.now().epochSeconds
        if (!accessStillEnabled(connection) || !oauthResourceMatches(connection.destination, tokens.resource)) return null
        val updates = McpHttpCredentialSlots.authorizationValues(tokens, receivedAt)
        val revision = try {
            storage.save(reservedRecord, updates)
        } finally {
            updates.values.forEach { it?.fill(0) }
        } ?: return null
        return McpSavedHttpConnection(
            connection.record.copy(revision = revision), connection.destination, connection.headers, tokens, receivedAt,
        )
    }

    private fun accessStillEnabled(connection: McpSavedHttpConnection): Boolean =
        connection.record.accessEnabled && connection.record.revision != null &&
            connection.record.expiresAtEpochMillis?.let { it > clock.now().toEpochMilliseconds() } != false
}

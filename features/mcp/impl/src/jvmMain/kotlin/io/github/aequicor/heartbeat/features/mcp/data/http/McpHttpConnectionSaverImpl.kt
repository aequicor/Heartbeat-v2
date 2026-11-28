package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpHttpConnectionSaverImpl(private val storage: McpConfigurationStorage) : McpHttpConnectionSaver {

    @Throwable(
        McpOAuthException::class,
        McpConfigurationLockException::class,
        McpDatabaseException::class,
        McpSecretStoreException::class,
        CancellationException::class,
    )
    override suspend fun save(
        record: McpConfigurationRecord,
        checked: McpHttpConnectionCheck.Ready,
        expiresAtCommit: (() -> Long)?,
    ): Long? {
        if (record.id != checked.connectionId || record.revision != checked.expectedRevision) return null
        val authorization = checked.authorization
        val receivedAt = checked.receivedAtEpochSeconds
        if (authorization != null && (receivedAt == null || !oauthResourceMatches(checked.destination, authorization.resource))) {
            throw McpOAuthException.TokenRejected()
        }
        val headerNames = checked.headers.keys.sorted()
        val parameters = buildJsonObject {
            put("endpoint", checked.destination.url.toString())
            put("allowLocalAddresses", checked.destination.allowLocalAddresses)
            put("headerNames", JsonArray(headerNames.map(::JsonPrimitive)))
        }
        val secrets = buildMap {
            for ((name, value) in checked.headers) put(McpHttpCredentialSlots.header(name), value.encodeToByteArray())
            putAll(McpHttpCredentialSlots.authorizationValues(authorization, receivedAt))
        }
        return try {
            storage.save(record.copy(transport = "http", parametersJson = parameters.toString()), secrets, expiresAtCommit)
        } finally {
            secrets.values.forEach { it?.fill(0) }
        }
    }
}

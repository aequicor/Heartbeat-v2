package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokens
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpHttpConnectionRestorerImpl(private val storage: McpConfigurationStorage) : McpHttpConnectionRestorer {

    @Throwable(
        McpHttpException::class,
        McpConfigurationLockException::class,
        McpDatabaseException::class,
        McpSecretStoreException::class,
        CancellationException::class,
    )
    override suspend fun restore(record: McpConfigurationRecord): McpSavedHttpConnection? {
        val revision = record.revision ?: return null
        val saved = storage.find(record.id)?.takeIf { it.revision == revision && it.transport == "http" } ?: return null
        val parameters = McpHttpReply.decodeJson(saved.parametersJson.encodeToByteArray())
        val allowLocal = (parameters["allowLocalAddresses"] as? JsonPrimitive)?.booleanOrNull
            ?: throw McpHttpException.InvalidEndpoint()
        val destination = McpHttpDestination.parse(parameters.text("endpoint"), allowLocal)
        val names = (parameters["headerNames"] as? JsonArray)?.map {
            (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content ?: throw McpHttpException.InvalidHeader()
        } ?: throw McpHttpException.InvalidHeader()
        val slots = names.map(McpHttpCredentialSlots::header).toSet()
        if (slots.size != names.size) throw McpHttpException.InvalidHeader()
        val secrets = storage.readSecrets(
            record.id, revision,
            slots + setOf(McpHttpCredentialSlots.registration, McpHttpCredentialSlots.accessToken, McpHttpCredentialSlots.refreshToken),
        ) ?: return null
        try {
            val headers = names.associateWith { secrets.requiredText(McpHttpCredentialSlots.header(it)) }
            val registrationBytes = secrets[McpHttpCredentialSlots.registration]
            if (registrationBytes == null) {
                if (McpHttpCredentialSlots.accessToken in secrets || McpHttpCredentialSlots.refreshToken in secrets) {
                    throw McpSecretStoreException()
                }
                return McpSavedHttpConnection(saved, destination, headers, null, null)
            }
            val registration = McpHttpReply.decodeJson(registrationBytes)
            val resource = registration.text("resource")
            if (!oauthResourceMatches(destination, resource)) throw McpSecretStoreException()
            val issuer = registration.text("issuer")
            McpHttpDestination.parse(issuer, allowLocalAddresses = false)
            val tokenEndpoint = McpHttpDestination.parse(registration.text("tokenEndpoint"), allowLocalAddresses = false)
            val receivedAt = registration.number("receivedAtEpochSeconds") ?: throw McpSecretStoreException()
            val lifetime = registration.number("validForSeconds")
            if ("validForSeconds" in registration && (lifetime == null || lifetime < 0)) throw McpSecretStoreException()
            val tokens = McpOAuthTokens(
                accessToken = secrets.requiredText(McpHttpCredentialSlots.accessToken),
                refreshToken = secrets[McpHttpCredentialSlots.refreshToken]?.let(::decodeSecret),
                validForSeconds = lifetime,
                issuer = issuer,
                resource = resource,
                clientId = registration.text("clientId"),
                tokenEndpoint = tokenEndpoint.url,
            )
            return McpSavedHttpConnection(saved, destination, headers, tokens, receivedAt)
        } finally {
            secrets.values.forEach { it.fill(0) }
        }
    }

    private fun JsonObject.text(key: String): String =
        (get(key) as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content ?: throw McpHttpException.InvalidResponse()

    private fun JsonObject.number(key: String): Long? =
        (get(key) as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.longOrNull

    private fun Map<String, ByteArray>.requiredText(key: String): String =
        get(key)?.let(::decodeSecret) ?: throw McpSecretStoreException()

    private fun decodeSecret(bytes: ByteArray): String = try {
        bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        throw McpSecretStoreException()
    }
}

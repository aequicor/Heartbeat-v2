package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokens
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object McpHttpCredentialSlots {

    const val accessToken = "http.oauth.accessToken"
    const val refreshToken = "http.oauth.refreshToken"
    const val registration = "http.oauth.registration"

    fun header(name: String): String = "http.header.${name.lowercase()}"

    fun authorizationValues(authorization: McpOAuthTokens?, receivedAt: Long?): Map<String, ByteArray?> = mapOf(
        accessToken to authorization?.accessToken?.encodeToByteArray(),
        refreshToken to authorization?.refreshToken?.encodeToByteArray(),
        registration to authorization?.let {
            buildJsonObject {
                put("issuer", it.issuer)
                put("resource", it.resource)
                put("clientId", it.clientId)
                put("tokenEndpoint", it.tokenEndpoint.toString())
                put("receivedAtEpochSeconds", receivedAt)
                it.validForSeconds?.let { lifetime -> put("validForSeconds", lifetime) }
            }.toString().encodeToByteArray()
        },
    )
}

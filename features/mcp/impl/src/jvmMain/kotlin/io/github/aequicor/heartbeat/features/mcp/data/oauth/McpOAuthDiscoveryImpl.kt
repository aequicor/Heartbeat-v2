package io.github.aequicor.heartbeat.features.mcp.data.oauth

import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpDestination
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Challenge
import okhttp3.HttpUrl
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpOAuthDiscoveryImpl(
    private val network: McpOAuthNetwork,
    private val registration: McpOAuthClientRegistration,
) : McpOAuthDiscovery {

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun discover(resource: HttpUrl, challenges: List<Challenge>): McpOAuthAuthorizationRequest {
        publicUrl(resource.toString())
        val resourceId = resource.toString().let {
            if (resource.encodedPath == "/" && resource.query == null) it.removeSuffix("/") else it
        }
        val bearer = challenges.filter { it.scheme.equals("Bearer", ignoreCase = true) }
        val metadataUrl = bearerValue(bearer, "resource_metadata")
        val resourceDocument = resourceMetadata(resource, metadataUrl)
        if (resourceDocument.text("resource") != resourceId && resourceDocument.text("resource") != resource.toString()) {
            throw McpOAuthException.InvalidMetadata()
        }
        val issuers = resourceDocument.strings("authorization_servers")
        val issuer = issuers.firstOrNull { it in registration.registeredClientIds } ?: issuers.firstOrNull()
            ?: throw McpOAuthException.InvalidMetadata()
        val issuerUrl = publicUrl(issuer)
        if (issuerUrl.query != null) throw McpOAuthException.InvalidMetadata()
        val server = issuerMetadata(issuerUrl)
        if (server.text("issuer") != issuer || "S256" !in server.strings("code_challenge_methods_supported")) {
            throw McpOAuthException.InvalidMetadata()
        }
        val authorizationEndpoint = publicUrl(server.text("authorization_endpoint") ?: throw McpOAuthException.InvalidMetadata())
        val tokenEndpoint = publicUrl(server.text("token_endpoint") ?: throw McpOAuthException.InvalidMetadata())
        val registeredClientId = registration.registeredClientIds[issuer]
        val suppliesIssuer = server["authorization_response_iss_parameter_supported"] == JsonPrimitive(true)
        if (registeredClientId == null && !suppliesIssuer) throw McpOAuthException.InvalidMetadata()
        val clientId = registeredClientId
            ?: registration.clientIdMetadataDocument?.takeIf { server["client_id_metadata_document_supported"] == JsonPrimitive(true) }
                ?.also(::publicUrl)
            ?: registerClient(server)
        if (clientId.isBlank()) throw McpOAuthException.ClientRegistrationRequired()

        val scope = bearerValue(bearer, "scope") ?: resourceDocument.strings("scopes_supported").joinToString(" ")
        return McpOAuthAuthorizationRequest(
            issuer = issuer,
            authorizationEndpoint = authorizationEndpoint,
            tokenEndpoint = tokenEndpoint,
            resource = requireNotNull(resourceDocument.text("resource")),
            clientId = clientId,
            scope = scope.takeIf(String::isNotEmpty)?.also(::validateScope),
            requireIssuerInCallback = suppliesIssuer,
        )
    }

    private suspend fun resourceMetadata(resource: HttpUrl, advertisedUrl: String?): JsonObject {
        if (advertisedUrl != null) return network.getMetadata(publicUrl(advertisedUrl).toString())
            ?: throw McpOAuthException.MetadataUnavailable()
        val path = resource.encodedPath.takeUnless { it == "/" }.orEmpty()
        val scoped = resource.newBuilder().encodedPath(protectedResourcePath + path).build()
        val root = resource.newBuilder().encodedPath(protectedResourcePath).query(null).build()
        return network.getMetadata(scoped.toString())
            ?: if (scoped != root) network.getMetadata(root.toString()) ?: throw McpOAuthException.MetadataUnavailable()
            else throw McpOAuthException.MetadataUnavailable()
    }

    private suspend fun issuerMetadata(issuer: HttpUrl): JsonObject {
        val path = issuer.encodedPath.trimEnd('/')
        val endpoints = listOf(
            "/.well-known/oauth-authorization-server$path",
            "/.well-known/openid-configuration$path",
            "$path/.well-known/openid-configuration",
        ).distinct()
        for (endpoint in endpoints) {
            network.getMetadata(issuer.newBuilder().encodedPath(endpoint).build().toString())?.let { return it }
        }
        throw McpOAuthException.MetadataUnavailable()
    }

    private suspend fun registerClient(server: JsonObject): String {
        val endpoint = server.text("registration_endpoint") ?: throw McpOAuthException.ClientRegistrationRequired()
        val redirect = "http://127.0.0.1$mcpOAuthCallbackPath"
        val metadata = buildJsonObject {
            put("client_name", "Heartbeat Lab")
            put("token_endpoint_auth_method", "none")
            put("redirect_uris", JsonArray(listOf(JsonPrimitive(redirect))))
            put("grant_types", JsonArray(listOf(JsonPrimitive("authorization_code"))))
            put("response_types", JsonArray(listOf(JsonPrimitive("code"))))
        }
        val registered = network.registerClient(publicUrl(endpoint).toString(), metadata)
        if (registered.text("token_endpoint_auth_method") != "none" ||
            "client_secret" in registered || redirect !in registered.strings("redirect_uris")
        ) throw McpOAuthException.ClientRegistrationRequired()
        return registered.text("client_id") ?: throw McpOAuthException.ClientRegistrationRequired()
    }

    private fun publicUrl(value: String): HttpUrl = try {
        McpHttpDestination.parse(value, allowLocalAddresses = false).url
    } catch (_: McpHttpException) {
        throw McpOAuthException.InvalidMetadata()
    }

    private fun bearerValue(challenges: List<Challenge>, key: String): String? {
        val values = challenges.mapNotNull { it.authParams[key] }.distinct()
        if (values.size > 1) throw McpOAuthException.InvalidMetadata()
        return values.singleOrNull()
    }

    private fun validateScope(value: String) {
        if (value.split(' ').any { token -> token.isEmpty() || token.any { it !in '!'..'~' || it == '"' || it == '\\' } }) {
            throw McpOAuthException.InvalidMetadata()
        }
    }

    private fun JsonObject.text(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.strings(key: String): List<String> {
        val value = get(key) ?: return emptyList()
        val values = value as? JsonArray ?: throw McpOAuthException.InvalidMetadata()
        return values.map { (it as? JsonPrimitive)?.takeIf { text -> text.isString }?.content ?: throw McpOAuthException.InvalidMetadata() }
    }

    private companion object {

        const val protectedResourcePath = "/.well-known/oauth-protected-resource"
    }
}

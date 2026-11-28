package io.github.aequicor.heartbeat.features.mcp.data.oauth

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes

internal class McpOAuthAuthorizationCodeFlowImpl(
    private val browser: McpOAuthBrowser,
    private val ioDispatcher: CoroutineDispatcher,
) : McpOAuthAuthorizationCodeFlow {

    private val randomness = SecureRandom()

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun authorize(request: McpOAuthAuthorizationRequest): McpOAuthGrant =
        withTimeoutOrNull(5.minutes) {
            withContext(ioDispatcher) { awaitGrant(request) }
        } ?: throw McpOAuthException.TimedOut()

    private suspend fun awaitGrant(request: McpOAuthAuthorizationRequest): McpOAuthGrant {
        val state = randomToken()
        val verifier = randomToken()
        val server = try {
            HttpServer.create(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 0), backlog)
        } catch (_: IOException) {
            throw McpOAuthException.CallbackUnavailable()
        } catch (_: SecurityException) {
            throw McpOAuthException.CallbackUnavailable()
        }
        val authority = "127.0.0.1:${server.address.port}"
        val redirectUri = "http://$authority$mcpOAuthCallbackPath"
        val callback = CompletableDeferred<String>()
        try {
            server.createContext(mcpOAuthCallbackPath) { exchange ->
                handleCallback(exchange, callback, authority, state, request)
            }
            server.start()
            val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))
            val url = request.authorizationEndpoint.newBuilder()
                .setQueryParameter("response_type", "code")
                .setQueryParameter("client_id", request.clientId)
                .setQueryParameter("resource", request.resource)
                .setQueryParameter("redirect_uri", redirectUri)
                .setQueryParameter("state", state)
                .setQueryParameter("code_challenge", challenge)
                .setQueryParameter("code_challenge_method", "S256")
                .removeAllQueryParameters("scope")
                .apply { request.scope?.let { addQueryParameter("scope", it) } }
                .build()
            browser.open(url)
            return McpOAuthGrant(callback.await(), verifier, redirectUri, request)
        } finally {
            callback.cancel()
            server.stop(0)
        }
    }

    private fun handleCallback(
        exchange: HttpExchange,
        callback: CompletableDeferred<String>,
        authority: String,
        state: String,
        request: McpOAuthAuthorizationRequest,
    ) {
        exchange.use {
            if (callback.isCompleted || it.requestMethod != "GET" || it.requestURI.rawPath != mcpOAuthCallbackPath ||
                it.requestHeaders["Host"] != listOf(authority) || !it.remoteAddress.address.isLoopbackAddress
            ) {
                reply(it, 400, "This authorization response was rejected.")
                return
            }
            val parameters = parseQuery(it.requestURI.rawQuery)
            val returnedState = parameters?.get("state")
            val returnedIssuer = parameters?.get("iss")
            if (parameters == null || returnedState == null ||
                !MessageDigest.isEqual(state.encodeToByteArray(), returnedState.encodeToByteArray()) ||
                returnedIssuer == null && request.requireIssuerInCallback ||
                returnedIssuer != null && returnedIssuer != request.issuer
            ) {
                reply(it, 400, "This authorization response was rejected.")
                return
            }

            val code = parameters["code"]
            val error = parameters["error"]
            when {
                !code.isNullOrEmpty() && error == null -> {
                    reply(it, 200, "Authorization response received. You can return to Heartbeat Lab.")
                    callback.complete(code)
                }
                !error.isNullOrEmpty() && code == null -> {
                    reply(it, 200, "Authorization did not complete. You can return to Heartbeat Lab.")
                    callback.completeExceptionally(McpOAuthException.AuthorizationDenied())
                }
                else -> reply(it, 400, "This authorization response was rejected.")
            }
        }
    }

    private fun parseQuery(raw: String?): Map<String, String>? {
        if (raw.isNullOrEmpty() || raw.length > maxQueryLength) return null
        val values = mutableMapOf<String, String>()
        try {
            for (part in raw.split('&')) {
                val index = part.indexOf('=')
                if (index <= 0) return null
                val key = URLDecoder.decode(part.substring(0, index), Charsets.UTF_8)
                val value = URLDecoder.decode(part.substring(index + 1), Charsets.UTF_8)
                if (values.put(key, value) != null) return null
            }
        } catch (_: IllegalArgumentException) {
            return null
        }
        return values
    }

    private fun reply(exchange: HttpExchange, status: Int, message: String) {
        val body = message.encodeToByteArray()
        try {
            exchange.responseHeaders.set("Content-Type", "text/plain; charset=utf-8")
            exchange.responseHeaders.set("Cache-Control", "no-store")
            exchange.responseHeaders.set("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'")
            exchange.responseHeaders.set("Referrer-Policy", "no-referrer")
            exchange.sendResponseHeaders(status, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        } catch (_: IOException) {
            // The browser may close after sending a valid response.
        }
    }

    private fun randomToken(): String = encode(ByteArray(32).also(randomness::nextBytes))

    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private companion object {

        const val backlog = 4
        const val maxQueryLength = 16 * 1024
    }
}

internal const val mcpOAuthCallbackPath = "/mcp/oauth/callback"

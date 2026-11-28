package io.github.aequicor.heartbeat.features.mcp.data.oauth

import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpDestination
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpException
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpReply
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class McpOAuthNetworkImpl(private val ioDispatcher: CoroutineDispatcher) : McpOAuthNetwork {

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun getMetadata(url: String): JsonObject? =
        request(url, null, ::metadataFailure)

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun registerClient(url: String, metadata: JsonObject): JsonObject =
        request(url, metadata.toString().toRequestBody("application/json".toMediaType()), ::registrationFailure)
            ?: throw registrationFailure()

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun requestToken(url: String, parameters: Map<String, String>): JsonObject {
        val form = FormBody.Builder().apply {
            for ((name, value) in parameters) add(name, value)
        }.build()
        return request(url, form, ::tokenFailure) ?: throw tokenFailure()
    }

    private suspend fun request(
        url: String,
        body: RequestBody?,
        failure: () -> McpOAuthException,
    ): JsonObject? = withContext(ioDispatcher) {
        val destination = try {
            McpHttpDestination.parse(url, allowLocalAddresses = false)
        } catch (_: McpHttpException) {
            throw McpOAuthException.InvalidMetadata()
        }
        val client = destination.newClientBuilder().callTimeout(30, TimeUnit.SECONDS).build()
        val request = Request.Builder().url(destination.url).header("Accept", "application/json")
        if (body != null) request.post(oneShot(body))
        try {
            suspendCancellableCoroutine { continuation ->
                val call = client.newCall(request.build())
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resumeWithException(failure())
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val result = response.use { decode(it, body == null, failure) }
                            continuation.resume(result)
                        } catch (_: IOException) {
                            continuation.resumeWithException(failure())
                        } catch (_: McpHttpException) {
                            continuation.resumeWithException(failure())
                        } catch (error: McpOAuthException) {
                            continuation.resumeWithException(error)
                        }
                    }
                })
            }
        } finally {
            client.connectionPool.evictAll()
        }
    }

    private fun oneShot(body: RequestBody): RequestBody = object : RequestBody() {
        override fun contentType(): MediaType? = body.contentType()

        override fun contentLength(): Long = body.contentLength()

        override fun isOneShot(): Boolean = true

        override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
    }

    private fun decode(response: Response, allowMissing: Boolean, failure: () -> McpOAuthException): JsonObject? {
        if (allowMissing && (response.code == 404 || response.code == 410)) return null
        if (!response.isSuccessful) throw failure()
        val type = response.body.contentType()
        if (type?.type != "application" || type.subtype != "json") throw failure()
        val source = response.body.source()
        if (source.request(maxJsonBytes + 1)) throw failure()
        return McpHttpReply.decodeJson(source.readByteArray())
    }

    private fun metadataFailure(): McpOAuthException = McpOAuthException.MetadataUnavailable()

    private fun registrationFailure(): McpOAuthException = McpOAuthException.ClientRegistrationRequired()

    private fun tokenFailure(): McpOAuthException = McpOAuthException.TokenRejected()

    private companion object {

        const val maxJsonBytes: Long = 128 * 1024
    }
}

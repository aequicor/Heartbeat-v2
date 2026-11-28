@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJsonException
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireProtocol.metadata
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireProtocol.revision
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireToolPage
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverRequest
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverResult
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsRequest
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.PaginatedRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.RequestId
import io.modelcontextprotocol.kotlin.sdk.types.toJSON
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class McpHttpTransportImpl(
    private val destination: McpHttpDestination,
    headers: Map<String, String>,
    private val ioDispatcher: CoroutineDispatcher,
    dns: Dns = Dns.SYSTEM,
    admitDispatch: (suspend () -> Boolean)? = null,
) : McpHttpTransport {

    private val lifecycle = Any()
    private val headers = headers.toMap()
    private var closed = false
    private val permits = Semaphore(maxConcurrentCalls)
    private val client = destination.newClientBuilder(dns).apply {
        if (admitDispatch != null) addNetworkInterceptor { chain ->
            val call = chain.call()
            if (call.isCanceled()) throw IOException("MCP request cancelled")
            // The network interceptor runs after connection acquisition and before HTTP headers are sent.
            val admitted = try {
                runBlocking { withTimeoutOrNull(5.seconds) { admitDispatch() } } == true
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("MCP dispatch interrupted")
            } catch (_: CancellationException) {
                throw IOException("MCP dispatch cancelled")
            }
            if (call.isCanceled()) throw IOException("MCP request cancelled")
            if (!admitted) throw DispatchDeniedException()
            chain.proceed(chain.request())
        }
    }
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    @Throwable(McpHttpException::class, CancellationException::class)
    override suspend fun discover(): DiscoverResult = exchange(
        DiscoverRequest(DiscoverRequestParams(meta = metadata)),
        decode = { McpJson.decodeFromJsonElement(DiscoverResult.serializer(), it) },
        timeout = 30.seconds,
    ).also { if (revision !in it.supportedVersions) throw McpHttpException.UnsupportedVersion() }

    @Throwable(McpHttpException::class, CancellationException::class)
    override suspend fun listTools(cursor: String?): McpWireTool.Page = exchange(
        ListToolsRequest(PaginatedRequestParams(cursor = cursor, meta = metadata)),
        decode = { result ->
            try {
                McpWireToolPage.decode(result, McpHttpToolHeaders::accepts)
            } catch (_: McpWireJsonException.InvalidMessage) {
                throw McpHttpException.InvalidResponse()
            }
        },
    )

    @Throwable(McpHttpException::class, CancellationException::class)
    override suspend fun callTool(tool: McpWireTool, arguments: JsonObject): CallToolResult = exchange(
        CallToolRequest(CallToolRequestParams(name = tool.descriptor.name, arguments = arguments, meta = metadata)),
        decode = { McpJson.decodeFromJsonElement(CallToolResult.serializer(), it) },
        tool = tool.descriptor.name,
        routingHeaders = McpHttpToolHeaders.values(tool.inputSchema, arguments),
    )

    override fun close() {
        synchronized(lifecycle) {
            closed = true
            client.dispatcher.cancelAll()
        }
        client.connectionPool.evictAll()
    }

    @Throwable(McpHttpException::class, CancellationException::class)
    private suspend fun <T> exchange(
        request: io.modelcontextprotocol.kotlin.sdk.types.Request,
        decode: (JsonObject) -> T,
        timeout: Duration = 120.seconds,
        tool: String? = null,
        routingHeaders: Map<String, String> = emptyMap(),
    ): T = withContext(ioDispatcher) {
        if (!permits.tryAcquire()) throw McpHttpException.LimitExceeded()
        try {
            val rpc = request.toJSON()
            val body = McpJson.encodeToString(rpc).encodeToByteArray()
            if (body.size > McpHttpReply.maxMessageBytes) throw McpHttpException.LimitExceeded()
            val id = McpJson.encodeToJsonElement(RequestId.serializer(), rpc.id) as JsonPrimitive
            val method = request.method.value
            val networkRequest = buildRequest(method, tool, routingHeaders, body)
            val reply = awaitReply(networkRequest, id, method == "server/discover", timeout)
            try {
                decode(reply)
            } catch (_: SerializationException) {
                throw McpHttpException.InvalidResponse()
            }
        } finally {
            permits.release()
        }
    }

    private fun buildRequest(
        method: String,
        tool: String?,
        routingHeaders: Map<String, String>,
        body: ByteArray,
    ): Request {
        val builder = Request.Builder().url(destination.url)
        val seenHeaders = mutableSetOf<String>()
        try {
            for ((name, value) in headers) {
                val lower = name.lowercase()
                if (!seenHeaders.add(lower) || lower in reservedHeaders || lower.startsWith("mcp-") ||
                    lower.startsWith("proxy-") || lower.startsWith("sec-")
                ) throw McpHttpException.InvalidHeader()
                builder.addHeader(name, value)
            }
            builder.header("Accept", "application/json, text/event-stream")
            // Give each HTTP/1.x POST a fresh connection while automatic retries are disabled.
            builder.header("Connection", "close")
            builder.header("MCP-Protocol-Version", revision)
            builder.header("Mcp-Method", method)
            if (tool != null) builder.header("Mcp-Name", McpHttpToolHeaders.encodeValue(tool))
            for ((name, value) in routingHeaders) builder.header(name, value)
        } catch (_: IllegalArgumentException) {
            throw McpHttpException.InvalidHeader()
        }
        val requestBody = object : RequestBody() {
            override fun contentType(): MediaType = "application/json".toMediaType()

            override fun contentLength(): Long = body.size.toLong()

            override fun isOneShot(): Boolean = true

            override fun writeTo(sink: BufferedSink) {
                sink.write(body)
            }
        }
        return builder.post(requestBody).build()
    }

    @Throwable(McpHttpException::class, CancellationException::class)
    private suspend fun awaitReply(
        request: Request,
        id: JsonPrimitive,
        discover: Boolean,
        timeout: Duration,
    ): JsonObject = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        call.timeout().timeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        continuation.invokeOnCancellation { call.cancel() }
        synchronized(lifecycle) {
            if (closed) {
                continuation.resumeWithException(McpHttpException.Network())
                return@suspendCancellableCoroutine
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(toNetworkFailure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val reply = response.use { McpHttpReply.decode(it, id, discover) }
                        continuation.resume(reply)
                    } catch (failure: McpHttpException) {
                        continuation.resumeWithException(failure)
                    } catch (failure: IOException) {
                        continuation.resumeWithException(toNetworkFailure(failure))
                    }
                }
            })
        }
    }

    private fun toNetworkFailure(error: IOException): McpHttpException = when (error) {
        is DispatchDeniedException -> McpHttpException.DispatchDenied()
        is McpHttpDestination.DeniedMcpRouteException -> McpHttpException.DestinationDenied()
        is InterruptedIOException -> McpHttpException.TimedOut()
        else -> McpHttpException.Network(error)
    }

    private class DispatchDeniedException : IOException("MCP dispatch denied")

    private companion object {

        const val maxConcurrentCalls = 8
        val reservedHeaders = setOf(
            "accept", "accept-encoding", "connection", "content-encoding", "content-length", "content-type", "cookie",
            "expect", "forwarded", "host", "keep-alive", "last-event-id", "origin", "te", "trailer",
            "transfer-encoding", "upgrade",
        )
    }
}

@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.core.process.ManagedStdioProcess
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireCatalog
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJsonException
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireProtocol
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireProtocol.metadata
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireRpcException
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireToolPage
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.CancelledNotification
import io.modelcontextprotocol.kotlin.sdk.types.CancelledNotificationParams
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverRequest
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverResult
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCRequest
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsRequest
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.PaginatedRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.Request
import io.modelcontextprotocol.kotlin.sdk.types.RequestId
import io.modelcontextprotocol.kotlin.sdk.types.toJSON
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import okio.buffer
import okio.sink
import okio.source
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class McpStdioConnectionImpl private constructor(
    private val process: ManagedStdioProcess,
    private val ioDispatcher: CoroutineDispatcher,
    private val timeouts: McpStdioTimeouts,
) : McpStdioConnection {

    private val input = process.stdout.source().buffer()
    private val output = process.stdin.sink().buffer()
    private val inFlight = Mutex()
    private val writer = Mutex()
    private val shutdown = Mutex()
    private val stopped = CompletableDeferred<Unit>()
    private val closing = AtomicBoolean()
    private val startedAt = TimeSource.Monotonic.markNow()
    private val idlePeriod = MutableStateFlow<IdlePeriod?>(IdlePeriod())
    private var closed = false

    override fun isAcceptingRequests(): Boolean =
        !closing.get() && startedAt.elapsedNow() < timeouts.lifetime &&
            idlePeriod.value?.let { it.startedAt.elapsedNow() < timeouts.idle } != false

    @Throwable(IOException::class, CancellationException::class)
    override suspend fun loadCatalog(admitDispatch: suspend () -> Boolean): List<McpWireTool> = try {
        withTimeoutOrNull(discoveryTimeout) {
            val discovered = exchange(DiscoverRequest(DiscoverRequestParams(meta = metadata)), discoveryTimeout, admitDispatch) {
                McpJson.decodeFromJsonElement(DiscoverResult.serializer(), it).also { discovery ->
                    if (McpWireProtocol.revision !in discovery.supportedVersions) {
                        throw IOException("The stdio server does not support MCP ${McpWireProtocol.revision}")
                    }
                }
            }
            if (discovered.capabilities.tools == null) return@withTimeoutOrNull emptyList()
            McpWireCatalog.read { cursor -> listTools(cursor, admitDispatch) }
        } ?: throw SocketTimeoutException("MCP stdio catalog timed out")
    } catch (failure: IOException) {
        stopAfter(failure)
        throw failure
    }

    @Throwable(IOException::class, CancellationException::class)
    override suspend fun callTool(
        tool: McpWireTool,
        arguments: JsonObject,
        admitDispatch: suspend () -> Boolean,
    ): CallToolResult = exchange(
        CallToolRequest(CallToolRequestParams(name = tool.descriptor.name, arguments = arguments, meta = metadata)),
        timeouts.call,
        admitDispatch,
    ) { McpJson.decodeFromJsonElement(CallToolResult.serializer(), it) }

    @Throwable(CancellationException::class)
    override suspend fun awaitClose() = stopped.await()

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun listTools(cursor: String?, admitDispatch: suspend () -> Boolean): McpWireTool.Page =
        exchange(ListToolsRequest(PaginatedRequestParams(cursor = cursor, meta = metadata)), discoveryTimeout, admitDispatch) {
            McpWireToolPage.decode(it)
        }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun <T> exchange(
        request: Request,
        timeout: Duration,
        admitDispatch: suspend () -> Boolean,
        decode: (JsonObject) -> T,
    ): T {
        if (!inFlight.tryLock()) throw IOException("An MCP stdio request is already in flight")
        try {
            if (!isAcceptingRequests()) {
                throw IOException("MCP stdio process has expired")
            }
            if (shutdown.withLock { closed }) throw IOException("MCP stdio connection is closed")
            idlePeriod.value = null
            val rpc = request.toJSON()
            return exchange(rpc, timeout, admitDispatch, decode)
        } finally {
            if (idlePeriod.value == null) idlePeriod.value = IdlePeriod()
            inFlight.unlock()
        }
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun <T> exchange(
        request: JSONRPCRequest,
        timeout: Duration,
        admitDispatch: suspend () -> Boolean,
        decode: (JsonObject) -> T,
    ): T = supervisorScope {
        var sent = false
        val response = async(ioDispatcher) {
            writer.withLock {
                if (!isAcceptingRequests() || !admitDispatch()) throw McpStdioDispatchDeniedException()
                currentCoroutineContext().ensureActive()
                McpStdioFrames.write(output, request)
                sent = true
            }
            readResponse(request.id)
        }
        try {
            val reply = withTimeoutOrNull(timeout) { response.await() } ?: throw SocketTimeoutException("MCP stdio request timed out")
            try {
                decode(McpWireProtocol.completeResult(reply))
            } catch (_: SerializationException) {
                throw McpWireJsonException.InvalidMessage()
            }
        } catch (failure: McpWireRpcException) {
            throw failure
        } catch (failure: McpStdioDispatchDeniedException) {
            throw failure
        } catch (failure: Exception) {
            response.cancel()
            stopAfter(failure) {
                if (sent && (failure is CancellationException || failure is SocketTimeoutException)) {
                    McpStdioFrames.write(output, CancelledNotification(CancelledNotificationParams(requestId = request.id)).toJSON())
                }
            }
            throw failure
        }
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun readResponse(id: RequestId): JsonObject {
        val expected = McpJson.encodeToJsonElement(RequestId.serializer(), id)
        repeat(maxNotificationsPerRequest + 1) { index ->
            currentCoroutineContext().ensureActive()
            val message = McpStdioFrames.read(input) ?: throw IOException("MCP stdout closed before a reply")
            if ("id" in message) {
                if (message["id"] != expected) throw McpWireJsonException.InvalidMessage()
                return message
            }
            if (index == maxNotificationsPerRequest) throw McpWireJsonException.LimitExceeded()
        }
        error("Unreachable MCP notification limit")
    }

    @Throwable(IOException::class)
    private fun discardStderr() {
        val buffer = ByteArray(8192)
        var remaining = maxStderrBytes
        while (true) {
            val count = process.stderr.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (count < 0) return
            remaining -= count
            if (remaining < 0) throw McpWireJsonException.LimitExceeded()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Throwable(CancellationException::class)
    private suspend fun awaitExpiry(): String {
        val expiredWhileIdle = withTimeoutOrNull(timeouts.lifetime - startedAt.elapsedNow()) {
            idlePeriod.transformLatest { period ->
                if (period != null) {
                    delay(timeouts.idle - period.startedAt.elapsedNow())
                    val expired = inFlight.withLock { idlePeriod.value === period }
                    if (expired) emit(Unit)
                }
            }.first()
        }
        return if (expiredWhileIdle == null) "MCP stdio maximum lifetime elapsed" else "MCP stdio idle timeout elapsed"
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun <T> run(operation: suspend (McpStdioConnection) -> T): T = supervisorScope {
        val expiry = async { awaitExpiry() }
        val work = async { operation(this@McpStdioConnectionImpl) }
        val result = try {
            select<T> {
                expiry.onAwait { throw SocketTimeoutException(it) }
                work.onAwait { it }
            }
        } catch (failure: kotlin.Throwable) {
            work.cancel()
            stopAfter(failure)
            throw failure
        } finally {
            expiry.cancel()
        }
        stop()
        result
    }

    private suspend fun stopAfter(failure: kotlin.Throwable, beforeEof: () -> Unit = {}) {
        try {
            stop(beforeEof)
        } catch (cleanup: IOException) {
            failure.addSuppressed(cleanup)
        }
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun stop(beforeEof: () -> Unit = {}) = withContext(NonCancellable) {
        shutdown.withLock {
            if (closed) return@withLock
            closing.set(true)
            val graceful = async(ioDispatcher) {
                try {
                    try {
                        writer.withLock { beforeEof() }
                    } finally {
                        process.stdin.close()
                    }
                    process.awaitExit(timeouts.shutdown)
                } catch (_: IOException) {
                    // The peer may have already closed its input. Still reap the process.
                }
            }
            try {
                withTimeoutOrNull(timeouts.shutdown) { graceful.await() }
            } finally {
                try {
                    withContext(ioDispatcher) { process.close() }
                    closed = true
                } finally {
                    stopped.complete(Unit)
                }
            }
        }
    }

    private class IdlePeriod {

        val startedAt = TimeSource.Monotonic.markNow()
    }

    companion object {

        private const val maxNotificationsPerRequest = 256
        private const val maxStderrBytes = 1024 * 1024
        private val discoveryTimeout = 30.seconds

        @Throwable(IOException::class, CancellationException::class)
        suspend fun <T> use(
            process: ManagedStdioProcess,
            ioDispatcher: CoroutineDispatcher,
            timeouts: McpStdioTimeouts = McpStdioTimeouts(),
            operation: suspend (McpStdioConnection) -> T,
        ): T = coroutineScope {
            val connection = McpStdioConnectionImpl(process, ioDispatcher, timeouts)
            launch(ioDispatcher) { connection.discardStderr() }
            connection.run(operation)
        }
    }
}

package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpoint
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpointFactory
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.domain.interactor.McpProjectGateway
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.HttpRequestLifecycle
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StreamableHttpServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsRequest
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.Method
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal class LoopbackMcpProjectEndpointFactoryImpl(
    private val appScope: AppCoroutineScope,
    private val storage: McpConfigurationStorage,
    private val gateway: McpProjectGateway,
) : McpProjectEndpointFactory {

    private val startup = Mutex()
    private val endpoints = ConcurrentHashMap<String, LoopbackMcpProjectEndpoint>()
    private val random = SecureRandom()
    private var port: Int? = null

    @Throwable(CancellationException::class)
    override suspend fun open(projectId: String): McpProjectEndpoint? {
        if (projectId.isBlank()) return null
        return register { id ->
            McpProjectEndpointCatalog(projectId, storage, gateway.bind(McpProjectSession(projectId, id)))
        }
    }

    override suspend fun openTool(
        name: String,
        description: String,
        inputSchema: String,
        submit: (String) -> String?,
    ): McpProjectEndpoint? = register { McpSessionToolCatalog(name, description, inputSchema, submit) }

    private suspend fun register(catalog: (String) -> McpEndpointCatalog): McpProjectEndpoint? = startup.withLock {
        if (endpoints.size >= maxEndpoints) return@withLock null
        appScope.coroutineContext.ensureActive()
        val listenerPort = port ?: startListener()?.also { port = it } ?: return@withLock null
        currentCoroutineContext().ensureActive()
        val sessionId = Uuid.random().toString()
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
        val endpoint = LoopbackMcpProjectEndpoint(
            "http://$loopback:$listenerPort/mcp/$sessionId", token, catalog(sessionId),
        ) { endpoints.remove(sessionId) }
        endpoints[sessionId] = endpoint
        endpoint
    }

    @Throwable(CancellationException::class)
    private suspend fun startListener(): Int? {
        val server = appScope.embeddedServer(CIO, host = loopback, port = 0, watchPaths = emptyList()) {
            install(HttpRequestLifecycle) { cancelCallOnClose = true }
            install(mcpProjectEndpointSchemaResponse)
            install(ContentNegotiation) { json(McpJson) }
            routing {
                route("/mcp/{session}") {
                    post { serve(call, call.parameters["session"]) }
                    get { rejectMethod(call) }
                    delete { rejectMethod(call) }
                }
            }
        }
        var started = false
        try {
            val assigned = withTimeoutOrNull(5.seconds) {
                server.startSuspend(wait = false)
                server.engine.resolvedConnectors().single().port
            } ?: return null
            started = true
            return assigned
        } catch (_: IOException) {
            return null
        } finally {
            if (!started) server.stop(0, 0)
        }
    }

    private suspend fun rejectMethod(call: ApplicationCall) {
        call.response.header(HttpHeaders.Allow, "POST")
        call.respond(HttpStatusCode.MethodNotAllowed)
    }

    @Throwable(CancellationException::class)
    private suspend fun serve(call: ApplicationCall, session: String?) {
        val endpoint = session?.let(endpoints::get)
        val authority = endpoint?.url?.substringAfter("://")?.substringBefore('/')
        val headers = call.request.headers
        val token = headers.getAll(HttpHeaders.Authorization)?.singleOrNull()
        val job = checkNotNull(currentCoroutineContext()[Job])
        if (endpoint == null || headers.getAll(HttpHeaders.Host)?.singleOrNull() != authority ||
            headers[HttpHeaders.Origin] != null || token == null || !endpoint.admit(token, job)
        ) {
            call.respond(HttpStatusCode.Forbidden)
            return
        }
        try {
            val completed = withTimeoutOrNull(150.seconds) {
                answer(call, endpoint.catalog)
                true
            }
            if (completed == null) job.cancel()
        } finally {
            endpoint.release(job)
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun answer(call: ApplicationCall, catalog: McpEndpointCatalog) {
        val protocolServer = Server(
            serverInfo = Implementation("Heartbeat", "1"),
            options = ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools())),
        )
        val transport = StreamableHttpServerTransport(
            StreamableHttpServerTransport.Configuration(enableJsonResponse = true, maxRequestBodySize = 1024 * 1024),
        ).apply { setSessionIdGenerator(null) }
        val sdkSession = protocolServer.createSession(transport)
        val page = AtomicReference<McpProjectEndpointPage?>(null)
        val pageMutex = Mutex()
        call.attributes.put(mcpCatalogPage, page)
        try {
            sdkSession.setRequestHandler<ListToolsRequest>(Method.Defined.ToolsList) { request, _ ->
                if (request.params?.cursor != null) {
                    ListToolsResult(tools = emptyList())
                } else {
                    pageMutex.withLock { page.get() ?: catalog.list().also(page::set) }.sdkResult
                }
            }
            sdkSession.setRequestHandler<CallToolRequest>(Method.Defined.ToolsCall) { request, _ ->
                catalog.call(request.name, request.arguments ?: JsonObject(emptyMap()))
            }
            transport.handleRequest(null, call)
        } finally {
            withContext(NonCancellable) { sdkSession.close() }
        }
    }

    private companion object {

        const val loopback = "127.0.0.1"
        const val maxEndpoints = 128
    }
}

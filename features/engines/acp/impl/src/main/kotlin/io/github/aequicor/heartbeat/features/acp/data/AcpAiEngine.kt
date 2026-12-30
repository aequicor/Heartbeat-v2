package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.AcpMethod.AgentMethods.V1
import com.agentclientprotocol.model.ListSessionsRequest
import com.agentclientprotocol.protocol.JsonRpcException
import com.agentclientprotocol.protocol.invoke
import com.agentclientprotocol.rpc.JsonRpcErrorCode
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineAuthResult
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpConnectionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpServer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionListConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionPage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnectionState
import io.github.aequicor.heartbeat.features.mcp.api.McpExecutableUnavailableException
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpoint
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpointFactory
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val DiagnosticsSettleTimeout = 500.milliseconds

@OptIn(UnstableApi::class)
internal class AcpAiEngine(
    private val currentKey: () -> AiEngineKey,
    private val launch: suspend () -> AcpProviderFactory.Launch,
    parentScope: CoroutineScope,
    private val projectDirectory: suspend (String) -> Path?,
    private val ungroupedDirectory: (() -> Path)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val endpointFactory: McpProjectEndpointFactory? = null,
    private val delegatedServers: McpDelegatedServerSource? = null,
    private val toolFactory: McpProjectEndpointFactory? = null,
) : AiEngine {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val lifecycle = Mutex()
    private var connection: AcpConnection? = null
    private var disposed = false
    private val openSessions = mutableMapOf<SessionKey, AcpSession>()
    private var diagnostics: AcpAgentDiagnostics? = null
    private val engineState = MutableStateFlow<AiEngineState>(AiEngineState.NotInitialized)
    private val sessionStatuses = MutableStateFlow<Map<SessionKey, SessionStatus>>(mapOf())

    override val key: AiEngineKey get() = currentKey()
    override val state = engineState.asStateFlow()
    override val sessions = sessionStatuses.asStateFlow()

    override fun dispatch(event: AiEngineEvent) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            lifecycle.withLock {
                if (!disposed) {
                    when (event) {
                        AiEngineEvent.Connect -> connect()
                        AiEngineEvent.Disconnect -> closeConnection()
                        is AiEngineEvent.AuthorizationCompleted -> authorizationCompleted(event.result)
                    }
                }
            }
        }
    }

    override suspend fun getListSessions(config: SessionListConfig): SessionPage {
        require(config is SessionListConfig.ByProject) { "ACP cannot list child sessions" }
        val cwd = requireNotNull(config.workingDirectory?.let(Path::of) ?: projectDirectory(config.projectId)) {
            "Project has no working directory"
        }
        return request { active ->
            checkNotNull(active.agent.agentCapabilities.sessionCapabilities.list) {
                "Agent does not support listing sessions"
            }
            val page = V1.SessionList(
                active.protocol,
                ListSessionsRequest(cwd = cwd.absolute(), cursor = config.cursor),
            )
            val keys = page.sessions.map { SessionKey(key, it.sessionId.value, it.title, it.cwd, it.updatedAt) }
            SessionPage(keys, page.nextCursor)
        }
    }

    override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session = request(120.seconds) { active ->
        require(existing == null || existing.engine.id == key.id) { "Session belongs to another engine" }
        val cached = existing?.let(openSessions::get)
        if (cached != null) {
            if (cached.state.value.status != SessionStatus.Closed) {
                require(cached.projectId == config.projectId) { "Session belongs to another project context" }
                return@request cached
            }
            releaseClosedSession(active, cached)
        }
        openSession(active, config, existing)
    }

    override suspend fun closeSession(key: SessionKey) {
        lifecycle.withLock {
            val session = openSessions[key] ?: return
            val active = checkNotNull(connection)
            session.terminate(SessionStatus.Closed, cancelTurn = true)
            withinRequestTimeout { releaseClosedSession(active, session) }
        }
    }

    private suspend fun releaseClosedSession(active: AcpConnection, session: AcpSession) {
        // Keep a locally closed session until the agent acknowledges release so a failed close can be retried.
        val key = session.key
        active.closeSession(key.id)
        openSessions.remove(key)
        active.forget(session)
        sessionStatuses.update { it - key }
    }

    override suspend fun dispose() {
        lifecycle.withLock {
            disposed = true
            try {
                closeConnection()
            } finally {
                scope.cancel()
            }
        }
    }

    private suspend fun closeConnection() {
        try {
            val active = connection ?: return
            openSessions.values.forEach { it.terminate(SessionStatus.Closed, cancelTurn = true) }
            withTimeoutOrNull(2.seconds) {
                coroutineScope {
                    for (session in openSessions.values) {
                        launch { flushSession(active, session.key.id) }
                    }
                }
            }
        } finally {
            disconnect(AiEngineState.NotInitialized)
        }
    }

    @Suppress("TooGenericExceptionCaught") // Shutdown must also release an unresponsive or closed agent.
    private suspend fun flushSession(active: AcpConnection, id: String) {
        try {
            active.closeSession(id)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Keep closing other sessions and stop the process even if this one fails.
        }
    }

    @Suppress("TooGenericExceptionCaught") // Publish launch and protocol failures at the engine boundary.
    private suspend fun connect() {
        if (connection != null) return
        engineState.value = AiEngineState.Connecting
        val collector = AcpAgentDiagnostics(scope, ioDispatcher)
        diagnostics = collector
        try {
            val active = startAgent(launch, scope, ioDispatcher, collector)
            connection = active
            withinRequestTimeout { active.initialize(supportsBooleanConfigOptions = true) }
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    active.awaitClosed()
                    lifecycle.withLock {
                        if (connection === active) disconnect(AiEngineState.Failed("ACP agent disconnected"))
                    }
                } finally {
                    active.close()
                }
            }
            engineState.value = AiEngineState.Ready
        } catch (error: CancellationException) {
            disconnect(AiEngineState.Failed(error.failureReason()))
            currentCoroutineContext().ensureActive()
            throw error
        } catch (error: Exception) {
            disconnect(AiEngineState.Failed(agentFailureReason(error, collector)))
        }
    }

    private fun disconnect(state: AiEngineState) {
        diagnostics?.close()
        diagnostics = null
        val status = if (state is AiEngineState.Failed) SessionStatus.Unavailable else SessionStatus.Closed
        openSessions.values.forEach { it.terminate(status) }
        openSessions.clear()
        sessionStatuses.value = mapOf()
        connection?.close()
        connection = null
        engineState.value = state
    }

    private fun authorizationCompleted(result: AiEngineAuthResult) {
        if (engineState.value !is AiEngineState.AuthorizationRequired) return
        when (result) {
            AiEngineAuthResult.Success -> engineState.value = AiEngineState.Ready
            AiEngineAuthResult.Cancelled -> disconnect(AiEngineState.NotInitialized)
            is AiEngineAuthResult.Failure -> disconnect(AiEngineState.Failed(result.reason))
        }
    }

    private suspend fun openSession(active: AcpConnection, config: SessionConfig, existing: SessionKey?): AcpSession {
        val requested = config.workingDirectory ?: existing?.workingDirectory
        val directory = requested?.let { Path.of(it).absolute() } ?: withContext(ioDispatcher) {
            requireNotNull(ungroupedDirectory).invoke().absolute()
        }
        val capabilities = active.agent.agentCapabilities
        val canAttach = !config.preview && capabilities.mcpCapabilities.http &&
            (existing == null || capabilities.loadSession || capabilities.sessionCapabilities.resume != null)
        val canDelegate = !config.preview &&
            (existing == null || capabilities.loadSession || capabilities.sessionCapabilities.resume != null)
        val endpoint = if (canAttach) openEndpoint(config, existing) else null
        var ownsEndpoint = true
        try {
            val approved = if (canDelegate) delegatedServers?.approvedFor(key.id).orEmpty() else emptyList()
            val delegated = try {
                withContext(ioDispatcher) { approved.map { resolveMcpServer(it, active.processEnvironment, Path.of(directory)) } }
            } catch (failure: McpExecutableUnavailableException) {
                recordMcpState(approved.map { it.id }.toSet(), McpDelegatedConnectionState.Disconnected)
                throw failure
            }
        val session = if (existing == null) {
            active.create(directory, endpoint, delegated) { id ->
                val sessionKey = SessionKey(key, id.value, workingDirectory = directory)
                newSession(
                    active, sessionKey, replay = false, projectId = config.projectId.takeUnless { config.preview },
                    endpoint = endpoint, delegated = delegated,
                )
            }
            } else {
                val sessionKey = SessionKey(key, existing.id, existing.title, directory, existing.updatedAt)
                val loading = newSession(active, sessionKey, capabilities.loadSession, config.projectId, endpoint, delegated)
                var reopened = false
                try {
                    active.reopen(loading, directory, endpoint, delegated)
                    reopened = true
                    loading
                } finally {
                    if (!reopened) {
                        active.forget(loading)
                        loading.terminate(SessionStatus.Closed)
                    }
                }
            }
            openSessions[session.key] = session
            ownsEndpoint = false
            sessionStatuses.update { it + (session.key to session.state.value.status) }
            session.opened()
            recordMcpState(delegated.map { it.id }.toSet(), McpDelegatedConnectionState.Connected)
            return session
        } finally {
            if (ownsEndpoint) endpoint?.close()
        }
    }

    private suspend fun openEndpoint(config: SessionConfig, existing: SessionKey?): McpProjectEndpoint? {
        val project = config.projectId
        val tool = config.tool
        return when {
            project != null -> endpointFactory?.open(project)
            existing == null && tool != null -> toolFactory?.openTool(
                tool.name, tool.description, tool.inputSchema, tool.submit,
            )
            else -> null
        }
    }

    private suspend fun recordMcpState(connectionIds: Set<String>, state: McpDelegatedConnectionState) {
        if (connectionIds.isEmpty()) return
        delegatedServers?.recordState(key.id, connectionIds, state)
    }

    private fun newSession(
        active: AcpConnection,
        key: SessionKey,
        replay: Boolean,
        projectId: String?,
        endpoint: McpProjectEndpoint?,
        delegated: List<McpDelegatedServerSource.Server>,
    ): AcpSession =
        AcpSession(
            key, currentKey, active.protocol, scope, replay,
            imagePrompts = active.agent.agentCapabilities.promptCapabilities.image,
            embeddedContext = active.agent.agentCapabilities.promptCapabilities.embeddedContext,
            projectId = projectId,
            mcpEndpoint = endpoint,
            mcpServers = delegated.map {
                SessionMcpServer(it.id, it.name, SessionMcpConnectionState.Connected)
            },
        ) { status ->
            sessionStatuses.update { if (key in it) it + (key to status) else it }
        }

    private suspend fun <T : Any> request(timeout: kotlin.time.Duration = 15.seconds, block: suspend (AcpConnection) -> T): T = lifecycle.withLock {
        val active = checkNotNull(connection) { "ACP engine is disconnected" }
        check(engineState.value == AiEngineState.Ready) { "ACP engine is not ready" }
        try {
            withTimeoutOrNull(timeout) { block(active) } ?: error("ACP request timed out")
        } catch (error: JsonRpcException) {
            if (error.code == JsonRpcErrorCode.AUTH_REQUIRED.code) {
                val auth = active.agent.authMethods.firstOrNull()?.id?.value
                engineState.value = if (auth == null) {
                    AiEngineState.Failed(error.message)
                } else {
                    AiEngineState.AuthorizationRequired(auth)
                }
                if (auth == null) disconnect(engineState.value)
            }
            throw error
        }
    }
}

internal suspend fun <T : Any> withinRequestTimeout(block: suspend () -> T): T =
    withTimeoutOrNull(15.seconds) { block() } ?: error("ACP request timed out")

internal fun Throwable.failureReason(): String = message ?: javaClass.simpleName

/** Name the failure and, when the agent left diagnostics, why it stopped starting. */
private suspend fun agentFailureReason(error: Throwable, collector: AcpAgentDiagnostics): String {
    collector.awaitStopped(DiagnosticsSettleTimeout)
    return listOfNotNull(error.failureReason(), collector.summary()).joinToString(" ")
}

/** Start the agent process and expose its ACP transport; the caller owns the returned connection. */
@Suppress("TooGenericExceptionCaught") // The process must be terminated when the transport cannot be built.
private suspend fun startAgent(
    launch: suspend () -> AcpProviderFactory.Launch,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
    collector: AcpAgentDiagnostics,
): AcpConnection = withContext(ioDispatcher) {
    val settings = launch()
    val builder = acpProcessBuilder(settings.command, settings.environment, ProcessBuilder.Redirect.PIPE)
    val processEnvironment = builder.environment().toMap()
    val process = builder.start()
    collector.attach(process)
    try {
        AcpConnection(process, scope, ioDispatcher, processEnvironment)
    } catch (error: Exception) {
        process.terminateTree()
        throw error
    }
}

private fun Path.absolute(): String {
    require(isAbsolute) { "ACP requires an absolute working directory" }
    return normalize().toString()
}

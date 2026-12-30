package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineProvider
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpointFactory
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import kotlinx.coroutines.CoroutineScope
import java.nio.file.Path

/** Creates a runtime that resolves its launch parameters when it connects. */
internal class AcpAiEngineProvider(
    override val key: AiEngineKey,
    private val launch: suspend () -> AcpProviderFactory.Launch,
    private val scope: CoroutineScope,
    private val projectDirectory: suspend (projectId: String) -> Path?,
    private val currentKey: () -> AiEngineKey = { key },
    private val ungroupedDirectory: (() -> Path)? = null,
    private val endpointFactory: McpProjectEndpointFactory? = null,
    private val delegatedServers: McpDelegatedServerSource? = null,
) : AiEngineProvider {

    init {
        require(key.connection == AiEngineConnection.ACP) { "An ACP engine key is required" }
    }

    override fun create(): AiEngine =
        AcpAiEngine(
            currentKey, launch, scope, projectDirectory, ungroupedDirectory,
            endpointFactory = endpointFactory, delegatedServers = delegatedServers, toolFactory = endpointFactory,
        )

    // This process is never shared with a worker. Do not attach project or delegated MCP servers.
    // The launch stays the connection's own and every permission request reaches the client: the
    // runtime never adapts to a particular agent.
    override fun createForAnalysis(directory: String): AiEngine =
        AcpAiEngine(
            currentKey, launch, scope,
            projectDirectory = { null }, ungroupedDirectory = { Path.of(directory) },
            toolFactory = endpointFactory,
        )
}

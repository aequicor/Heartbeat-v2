package io.github.aequicor.heartbeat.features.mcp.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public fun interface McpDelegatedServerSource {

    @Throwable(CancellationException::class)
    public suspend fun approvedFor(engineId: String): List<Server>

    /** Emits on collection and after a committed configuration or engine-state change. */
    public val changes: Flow<Unit> get() = flowOf(Unit)

    /** Remembers the result of the latest attempt to hand these connections to [engineId]. */
    @Throwable(CancellationException::class)
    public suspend fun recordState(
        engineId: String,
        connectionIds: Set<String>,
        state: McpDelegatedConnectionState,
    ): Unit = Unit

    public class Server(
        public val id: String,
        public val executable: String,
        public val arguments: List<String>,
        public val environment: Map<String, String>,
        public val prefix: McpDelegatedLaunchDetails.Prefix = McpDelegatedLaunchDetails.Prefix.Executable,
        public val name: String = id,
        public val state: McpDelegatedConnectionState = McpDelegatedConnectionState.Unknown,
    )
}

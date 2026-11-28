package io.github.aequicor.heartbeat.features.mcp.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface McpDelegatedConnections {

    public fun engines(): List<Engine>

    @Throwable(CancellationException::class)
    public suspend fun prepare(draft: McpDelegatedLaunchDraft): Result<McpDelegatedLaunchApproval>

    /** Invoked after the user approves the exact prepared launch. */
    @Throwable(CancellationException::class)
    public suspend fun enable(approved: McpDelegatedLaunchApproval): Result<String>

    public class Engine(public val id: String, public val name: String)
}

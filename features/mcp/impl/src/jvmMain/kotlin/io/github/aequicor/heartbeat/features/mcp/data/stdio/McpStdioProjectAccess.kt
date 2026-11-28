package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.core.process.ManagedStdioProcess
import java.io.IOException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** The storage and launcher ports for one revision of a project's local MCP connection. */
internal interface McpStdioProjectAccess {

    val key: Key

    val revision: Long

    @Throwable(IOException::class, CancellationException::class)
    suspend fun isCurrent(): Boolean

    /** Completes when access ends, including revocation, a revision change, or expiration. */
    @Throwable(IOException::class, CancellationException::class)
    suspend fun awaitInvalidation()

    /** Begins with fresh artifact and sandbox verification. */
    @Throwable(IOException::class)
    fun startProcess(): ManagedStdioProcess

    data class Key(val projectId: String, val connectionId: String) {

        init {
            require(projectId.isNotBlank() && connectionId.isNotBlank())
        }
    }
}

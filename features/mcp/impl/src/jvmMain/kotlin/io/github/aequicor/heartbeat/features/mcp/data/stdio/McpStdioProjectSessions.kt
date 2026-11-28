package io.github.aequicor.heartbeat.features.mcp.data.stdio

import java.io.IOException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpStdioProjectSessions {

    @Throwable(IOException::class, CancellationException::class)
    suspend fun <T> use(access: McpStdioProjectAccess, operation: suspend (McpStdioConnection) -> T): T
}

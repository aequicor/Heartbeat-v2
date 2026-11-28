package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.core.process.ManagedStdioProcess
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import java.io.IOException
import kotlin.Throws as Throwable

/** A platform implementation is available only after it can enforce the complete sandbox policy. */
internal fun interface McpStdioProjectProcessLauncher {

    @Throwable(IOException::class)
    fun start(record: McpConfigurationRecord, projectId: String): ManagedStdioProcess
}

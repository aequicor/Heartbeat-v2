package io.github.aequicor.heartbeat.features.mcp.data.protocol

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal object McpWireCatalog {

    private const val maxPages = 64
    private const val maxTools = 1024
    private const val maxCatalogBytes = 2 * 1024 * 1024

    @Throwable(McpWireJsonException::class, CancellationException::class)
    suspend fun read(listPage: suspend (String?) -> McpWireTool.Page): List<McpWireTool> {
        val cursors = mutableSetOf<String>()
        val tools = linkedMapOf<String, McpWireTool>()
        var byteCount = 0
        var cursor: String? = null
        repeat(maxPages) {
            val page = listPage(cursor)
            for (tool in page.tools) {
                if (tools.put(tool.descriptor.name, tool) != null) throw McpWireJsonException.InvalidMessage()
                byteCount += tool.encodedSize
                if (tools.size > maxTools || byteCount > maxCatalogBytes) throw McpWireJsonException.LimitExceeded()
            }
            val next = page.nextCursor ?: return tools.values.toList()
            if (!cursors.add(next)) throw McpWireJsonException.InvalidMessage()
            cursor = next
        }
        throw McpWireJsonException.LimitExceeded()
    }
}

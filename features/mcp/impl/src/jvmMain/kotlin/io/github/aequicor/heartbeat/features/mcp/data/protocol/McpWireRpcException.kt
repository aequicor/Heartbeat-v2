package io.github.aequicor.heartbeat.features.mcp.data.protocol

import java.io.IOException

internal class McpWireRpcException(val code: Int) : IOException("MCP server returned RPC error $code")

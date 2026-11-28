package io.github.aequicor.heartbeat.features.mcp.data.exception

internal class McpSecretStoreException(cause: Exception? = null) :
    Exception("The system credential store is unavailable", cause)

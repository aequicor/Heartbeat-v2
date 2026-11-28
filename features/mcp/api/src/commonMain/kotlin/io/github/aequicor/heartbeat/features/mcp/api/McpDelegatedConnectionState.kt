package io.github.aequicor.heartbeat.features.mcp.api

/** The last known result of handing a delegated MCP connection to one engine. */
public enum class McpDelegatedConnectionState {

    /** The connection has never been checked with this engine. */
    Unknown,

    /** The engine accepted the connection in a live session. */
    Connected,

    /** The last session could not start the connection for this engine. */
    Disconnected,
}

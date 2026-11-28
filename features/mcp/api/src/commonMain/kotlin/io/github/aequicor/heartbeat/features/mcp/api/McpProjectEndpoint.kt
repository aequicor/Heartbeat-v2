package io.github.aequicor.heartbeat.features.mcp.api

/** An endpoint issued by Heartbeat for one engine session. */
public interface McpProjectEndpoint {

    public val url: String

    public val bearerToken: String

    /** Revokes the endpoint and cancels its active calls. This operation is idempotent. */
    public fun close()
}

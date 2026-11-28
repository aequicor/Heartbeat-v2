package io.github.aequicor.heartbeat.features.mcp.api

public class McpHttpConnectionDraft(
    public val id: String,
    public val expectedRevision: Long?,
    public val endpoint: String,
    public val allowLocalAddresses: Boolean,
    public val headers: List<Header>,
) {

    /** A null value represents an unchanged, masked value from the same endpoint. */
    public class Header(public val name: String, public val value: String?)
}

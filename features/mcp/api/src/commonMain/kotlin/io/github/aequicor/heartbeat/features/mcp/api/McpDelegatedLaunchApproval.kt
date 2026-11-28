package io.github.aequicor.heartbeat.features.mcp.api

/** A prepared launch shown to the user before enabling delegation. */
public interface McpDelegatedLaunchApproval {

    public val name: String

    public val details: McpDelegatedLaunchDetails
}

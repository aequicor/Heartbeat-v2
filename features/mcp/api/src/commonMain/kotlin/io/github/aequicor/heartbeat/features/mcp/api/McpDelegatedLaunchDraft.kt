package io.github.aequicor.heartbeat.features.mcp.api

public class McpDelegatedLaunchDraft(
    public val id: String,
    public val revision: Long?,
    public val name: String,
    public val details: McpDelegatedLaunchDetails,
    public val environment: List<Variable>,
) {

    public class Variable(public val name: String, public val value: String?)
}

package io.github.aequicor.heartbeat.features.aiengine.api.session

/** One host function scoped to a fresh session. The caller owns validation and the result. */
public class SessionTool(
    public val name: String,
    public val description: String,
    public val inputSchema: String,
    /** Returns feedback for invalid arguments, or null when accepted. */
    public val submit: (String) -> String?,
)

package io.github.aequicor.heartbeat.features.mcp.api

public interface McpConnectionCheck {

    public sealed interface Outcome {

        public class Verified(public val check: McpConnectionCheck, public val tools: List<Tool>) : Outcome

        public class AuthorizationRequired(public val check: McpConnectionCheck) : Outcome
    }

    public class Tool(public val name: String, public val description: String?, public val fingerprint: String)
}

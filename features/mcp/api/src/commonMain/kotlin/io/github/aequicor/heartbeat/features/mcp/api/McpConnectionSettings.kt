package io.github.aequicor.heartbeat.features.mcp.api

public class McpConnectionSettings(
    public val id: String,
    public val revision: Long,
    public val name: String,
    public val transport: Transport,
    public val endpoint: String?,
    public val allowLocalAddresses: Boolean,
    public val headerNames: List<String>,
    public val duration: Duration,
    public val expiresAtEpochMillis: Long?,
    public val accessEnabled: Boolean,
    public val projects: List<ProjectAccess>,
    public val delegated: McpDelegatedLaunchDetails? = null,
) {

    public enum class Transport {
        Http,
        Stdio,
        Agent,
    }

    public enum class Duration(public val seconds: Long?) {
        FiveMinutes(300), FifteenMinutes(900), ThirtyMinutes(1800), OneHour(3600),
        ThreeHours(10800), SixHours(21600), Unlimited(null),
    }

    public class ProjectAccess(public val projectId: String, public val permissions: List<ToolPermission>)

    public class ToolPermission(public val name: String, public val fingerprint: String, public val mode: Mode)

    public enum class Mode {
        Denied, Confirm, Allowed,
    }
}

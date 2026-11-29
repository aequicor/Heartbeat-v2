package io.github.aequicor.heartbeat.features.mcp.presentation.wizard

import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionCheck
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnections
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchApproval
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails.Prefix

public data class McpWizardState(
    val connections: List<McpConnectionSettings> = emptyList(),
    val projects: List<Project> = emptyList(),
    val search: String = "",
    val loading: Boolean = true,
    val message: String? = null,
    val editor: Editor? = null,
) {

    public enum class Step { Connection, Projects, Tools }

    public class Project(val id: String, val title: String)

    public data class Header(val name: String, val value: String?)

    public data class Agent(
        val engines: List<McpDelegatedConnections.Engine> = emptyList(),
        val selectedEngines: Set<String> = emptySet(),
        val prefix: Prefix = Prefix.Npx,
        val executable: String = "",
        val manualPath: Boolean = false,
        val target: String = "",
        val arguments: String = "",
        val environment: List<Header> = emptyList(),
        val approval: McpDelegatedLaunchApproval? = null,
    )

    public data class Editor(
        val id: String,
        val saved: McpConnectionSettings? = null,
        val name: String = "",
        val endpoint: String = "",
        val allowLocalAddresses: Boolean = false,
        val headers: List<Header> = emptyList(),
        val duration: McpConnectionSettings.Duration = McpConnectionSettings.Duration.OneHour,
        val transport: McpConnectionSettings.Transport = McpConnectionSettings.Transport.Http,
        val step: Step = Step.Connection,
        val checking: Boolean = false,
        val saving: Boolean = false,
        val dirty: Boolean = false,
        val message: String? = null,
        val verification: McpConnectionCheck.Outcome? = null,
        val selectedProjects: Set<String> = emptySet(),
        val tools: Map<String, List<McpConnectionSettings.ToolPermission>> = emptyMap(),
        val toolProject: String? = null,
        val projectsUnavailable: Boolean = false,
        val expiresAtEpochMillis: Long? = saved?.expiresAtEpochMillis,
        val agent: Agent = Agent(),
    ) {

        // Enable only when the desktop runtime can enforce every mandatory sandbox limit.
        public val localSandboxAvailable: Boolean
            get() = false
    }
}

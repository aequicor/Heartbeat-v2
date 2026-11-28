package io.github.aequicor.heartbeat.features.mcp.data.entity

internal data class McpConfigurationRecord(
    val id: String,
    val name: String,
    val transport: String,
    val parametersJson: String,
    val durationSeconds: Long?,
    val expiresAtEpochMillis: Long?,
    val accessEnabled: Boolean,
    val revision: Long?,
    val projects: List<ProjectAccess>,
    val secretReferences: Map<String, String>,
) {

    data class ProjectAccess(
        val projectId: String,
        val resourceScopeJson: String,
        val tools: List<ToolPermission>,
    )

    data class ToolPermission(
        val name: String,
        val mode: String,
        val definitionFingerprint: String,
    )
}

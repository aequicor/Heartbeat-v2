/**
 * Files and mappings are shared by the database and workspace adapters. Restrict those
 * individual imports instead of permitting a dependency cycle between their whole packages.
 */
internal object AdapterDataRules {

    private val storageValues = setOf("data.model", "data.entity", "data.dto", "data.exception")
    private val allowedPackages = mapOf(
        "data.dto" to setOf("domain.model"),
        "data.entity" to setOf("api", "db", "domain.model"),
        "data.model" to setOf("domain.model"),
        "data.exception" to setOf(),
        "data.dao" to storageValues + setOf("db", "domain.model", "domain.util"),
        "data.workspace" to setOf("data.dao", "data.dto", "data.model", "db", "domain.model", "domain.exception"),
        "data.datasource" to storageValues + setOf(
            "api", "db", "data.dao", "domain.model", "domain.exception", "domain.util", "domain.datasource",
        ),
    )

    private val sharedImports = mapOf(
        "data.dao" to setOf(
            "data.datasource.HtmlDirectoryPrefix", "data.datasource.ManagedAttachmentFiles",
            "data.datasource.toDomain", "data.workspace.attachmentFileSystem",
        ),
        "data.workspace" to setOf(
            "data.datasource.AgentArtifactPart", "data.datasource.ManagedAttachmentFiles", "data.datasource.toDomain",
            "presentation.chat.AiStudioScreenState", "presentation.chat.AuroraChat",
            "presentation.chat.AuroraWorkspace",
            "presentation.chat.StudioWorkspaceMetadata", "presentation.chat.display", "presentation.chat.forTurn",
            "presentation.chat.toNavigationStatus", "presentation.chat.workState",
        ),
        "data.datasource" to setOf(
            "data.workspace.attachmentFileSystem", "domain.usecase.ReadSubagentHistoryUseCase.Subagent",
            "presentation.chat.AiStudioScreenState.File", "presentation.chat.AiStudioScreenState.ImageAttachment",
            "presentation.chat.AttachmentReferenceResolver", "presentation.chat.DraftAttachmentImageLoader",
            "presentation.chat.attachmentLocation",
        ),
    )

    fun isKnown(role: String): Boolean = role in allowedPackages

    fun allows(role: String, target: String): Boolean {
        val allowed = allowedPackages[role] ?: return false
        return target.startsWith("$role.") || allowed.any { target.startsWith("$it.") } ||
            sharedImports[role].orEmpty().any { target == it || target.startsWith("$it.") }
    }
}

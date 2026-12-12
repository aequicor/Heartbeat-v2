/**
 * Architecture Naming Convention from `docs/specs/architecture.md`
 * ("Соглашения по именованию"): a declaration gets its role from the package it
 * resides in, and the role fixes the name.
 *
 * The rules are pure so every convention is unit-tested directly; the Konsist
 * test only extracts package, kind, visibility and annotations from the PSI and
 * feeds them here. Only top-level declarations are checked: nested Action and
 * Effect members take the name of their intent, not of an architectural role.
 */
internal enum class DeclarationKind { CLASS, INTERFACE, OBJECT, FUNCTION, OTHER }

internal object NamingRules {

    private const val FEATURE_PACKAGE = "io.github.aequicor.heartbeat.features"

    private const val AI_ENGINE_SESSION_API = "$FEATURE_PACKAGE.aiengine.api.session"

    private const val DESIGN_SYSTEM_PACKAGE = "io.github.aequicor.heartbeat.designsystem"

    /** State holders are Stores; these names belong to other presentation frameworks. */
    private val foreignStateHolderSuffixes = listOf("Controller", "ViewModel")

    private val mapperFunction = Regex("""to[A-Z]\w*""")

    /**
     * Returns the violation message, or `null` when [declarationName] follows the
     * convention of [packageName]. Declarations outside the feature and Design
     * System packages have no naming rule.
     */
    fun violation(
        packageName: String,
        declarationKind: DeclarationKind,
        declarationName: String,
        isPublic: Boolean = true,
        annotations: List<String> = listOf(),
        projectPath: String? = null,
    ): String? = when {
        foreignStateHolderSuffixes.any(declarationName::endsWith) ->
            "features must name the state holder <Feature>Store, not $declarationName"

        packageName.startsWith("$DESIGN_SYSTEM_PACKAGE.") ->
            violationInDesignSystem(declarationName, declarationKind, isPublic)

        else -> featureViolation(packageName, declarationKind, declarationName, isPublic, annotations, projectPath)
    }

    private fun featureViolation(
        packageName: String,
        declarationKind: DeclarationKind,
        declarationName: String,
        isPublic: Boolean,
        annotations: List<String>,
        projectPath: String?,
    ): String? {
        val path = featurePath(packageName)
        return when {
            path == null -> null
            packageName == AI_ENGINE_SESSION_API -> if (declarationName.startsWith("AiEngine")) {
                "session API declaration must omit the AiEngine prefix: $declarationName"
            } else {
                null
            }
            // These cross-feature contracts use the protocol or product name.
            isApiPackage(packageName) && isSharedContract(path.first(), declarationName) -> null
            isApiPackage(packageName) ->
                apiContractViolation(featureName(path.first(), projectPath), declarationName)

            // File parsing and scanning helpers are internal to the AI Studio adapter.
            packageName == "$FEATURE_PACKAGE.aistudio.data.datasource" && !isPublic &&
                declarationKind == DeclarationKind.CLASS && declarationName in attachmentHelpers -> null
            // Only exported entry points are screens. Internal composables can be helpers.
            path.drop(1) == listOf("ui") && !isPublic -> null
            else -> roleViolation(path, declarationKind, declarationName, annotations, projectPath)
        }
    }

    /**
     * The `api` package is the feature's public surface, not only its Store contracts, so the
     * rule fixes the feature prefix and leaves the rest of the name to the role or the domain:
     * `EditorNote` and `EditorService` are valid declarations next to `EditorStore`.
     */
    private fun apiContractViolation(feature: String, declarationName: String): String? =
        if (declarationName.startsWith(feature)) {
            null
        } else {
            "api declaration must start with $feature: $declarationName"
        }

    private val attachmentHelpers = setOf(
        "ManagedAttachmentFiles", "PromptReferenceEntry", "PromptReferenceScanner", "ChatToolDiff",
    )

    private fun isSharedContract(feature: String, name: String): Boolean = when (feature) {
        "aienginefacade" -> name.startsWith("Acp") || name == "EngineSettingsRoutes"
        "aistudio" -> name == "StudioLocalProjectCatalog"
        "acp" -> name == "ProbeCleanup"
        else -> false
    }

    private fun roleViolation(
        path: List<String>,
        declarationKind: DeclarationKind,
        declarationName: String,
        annotations: List<String>,
        projectPath: String?,
    ): String? {
        val feature = featureName(path.first(), projectPath)
        return when (path.drop(1)) {
            listOf("domain", "usecase") -> suffixViolation(
                role = "use case",
                suffix = "UseCase",
                declarationName = if (declarationKind == DeclarationKind.CLASS) {
                    declarationName.removeSuffix("Impl")
                } else declarationName,
                declarationKind = declarationKind,
                typesOnly = true,
            )

            listOf("domain", "repository") -> repositoryContractViolation(
                declarationName,
                declarationKind,
            )

            listOf("data", "datasource") -> dataSourceViolation(declarationName, declarationKind)

            listOf("data", "dto") -> suffixViolation(
                role = "DTO",
                suffix = "Dto",
                declarationName = declarationName,
                declarationKind = declarationKind,
                typesOnly = true,
            )

            listOf("data", "mapper") -> mapperViolation(declarationName, declarationKind)

            listOf("data", "repository") -> suffixViolation(
                role = "repository implementation",
                suffix = "Repository",
                declarationName = declarationName,
                declarationKind = declarationKind,
                typesOnly = true,
            )

            listOf("presentation") -> storeViolation(feature, declarationName, declarationKind)

            listOf("presentation", "mapper") -> mapperViolation(declarationName, declarationKind)

            listOf("di") -> metroBindingViolation(declarationKind, declarationName)

            listOf("component") -> componentViolation(feature, declarationName, declarationKind)

            listOf("ui") -> screenViolation(declarationName, declarationKind, annotations)

            else -> null
        }
    }

    private fun metroBindingViolation(
        declarationKind: DeclarationKind,
        declarationName: String,
    ): String? = when {
        declarationKind.isType() && !declarationName.startsWith("Default") ->
            "Metro binding must start with Default: $declarationName"

        else -> null
    }

    private fun violationInDesignSystem(
        declarationName: String,
        declarationKind: DeclarationKind,
        isPublic: Boolean,
    ): String? = when {
        !isPublic || declarationName.startsWith("Hb") -> null
        declarationKind == DeclarationKind.FUNCTION && declarationName.startsWith("rememberHb") -> null
        else -> "design system public API must start with Hb: $declarationName"
    }

    private fun repositoryContractViolation(
        declarationName: String,
        declarationKind: DeclarationKind,
    ): String? = when {
        !declarationKind.isType() -> null
        declarationName.startsWith("Default") ->
            "repository implementation belongs to data.repository: $declarationName"

        !declarationName.endsWith("Repository") ->
            "repository contract must end with Repository: $declarationName"

        else -> null
    }

    private fun dataSourceViolation(
        declarationName: String,
        declarationKind: DeclarationKind,
    ): String? = when {
        !declarationKind.isType() -> null
        declarationName.endsWith("DataSource") || declarationName.endsWith("Dto") -> null
        // The suffix is checked against the implemented interface by ArchitectureTest.
        declarationKind == DeclarationKind.CLASS && declarationName.endsWith("Impl") -> null
        else -> "data source must end with DataSource and its DTO with Dto: $declarationName"
    }

    // MCP has parallel desktop, transport and storage adapters for the same contracts.
    private val mcpPlatform = Regex("^(Desktop|Jvm|Loopback|System|Linux|Mac|Unavailable|Windows)Mcp")
    private val mcpTransport = Regex("^Mcp(Desktop|Http|Stdio|Stored)")

    fun matchesImplementation(implementation: String, contract: String): Boolean {
        if (!implementation.endsWith("Impl")) return false
        val stem = implementation.removeSuffix("Impl")
        return when {
            stem == contract -> true
            !contract.startsWith("Mcp") -> false
            else -> stem.replaceFirst(mcpPlatform, "Mcp") == contract ||
                stem.replaceFirst(mcpTransport, "Mcp") == contract ||
                stem == contract + "DataSource"
        }
    }

    private fun mapperViolation(
        declarationName: String,
        declarationKind: DeclarationKind,
    ): String? = when {
        declarationKind == DeclarationKind.FUNCTION -> mapperFunctionViolation(declarationName)

        declarationKind.isType() && !declarationName.endsWith("Mapper") ->
            "mapper class must end with Mapper: $declarationName"

        else -> null
    }

    private fun storeViolation(
        feature: String,
        declarationName: String,
        declarationKind: DeclarationKind,
    ): String? = when {
        declarationKind.isType() && declarationName != "Default${feature}Store" ->
            "store implementation must be named Default${feature}Store: $declarationName"

        else -> null
    }

    private fun mapperFunctionViolation(declarationName: String): String? =
        if (mapperFunction.matches(declarationName)) {
            null
        } else {
            "mapper function must be named to<Type>: $declarationName"
        }

    private fun componentViolation(
        feature: String,
        declarationName: String,
        declarationKind: DeclarationKind,
    ): String? {
        if (!declarationKind.isType()) {
            return null
        }
        val allowed = setOf(
            "${feature}Component",
            "${feature}ComponentFactory",
            "${feature}FeatureEntry",
            "Default${feature}Component",
            "Default${feature}ComponentFactory",
            "Default${feature}FeatureEntry",
        )
        val aiStudioChildComponent = feature == "AiStudio" && when (declarationKind) {
            DeclarationKind.INTERFACE -> declarationName == "ProjectsSessionsComponent"
            DeclarationKind.CLASS -> declarationName == "DefaultProjectsSessionsComponent"
            else -> false
        }
        val childComponent = aiStudioChildComponent || areaComponentName(feature, declarationName, declarationKind)
        return if (declarationName in allowed || declarationName.endsWith("FeatureEntry") || childComponent) {
            null
        } else {
            "component must be <Feature>Component or <Feature>FeatureEntry: $declarationName"
        }
    }

    internal fun areaComponentName(feature: String, name: String, kind: DeclarationKind): Boolean =
        name.startsWith(feature) && when (kind) {
            DeclarationKind.INTERFACE -> name.endsWith("Component") || name.endsWith("ComponentFactory")
            DeclarationKind.CLASS -> name.endsWith("ComponentImpl") || name.endsWith("ComponentFactoryImpl")
            else -> false
        }

    internal fun isUiEntryPoint(name: String): Boolean = name.endsWith("Screen") || name.endsWith("Host")

    private fun screenViolation(
        declarationName: String,
        declarationKind: DeclarationKind,
        annotations: List<String>,
    ): String? = when {
        declarationKind != DeclarationKind.FUNCTION -> null
        "Composable" !in annotations -> null
        !isUiEntryPoint(declarationName) -> "screen composable must end with Screen: $declarationName"
        else -> null
    }

    private fun suffixViolation(
        role: String,
        suffix: String,
        declarationName: String,
        declarationKind: DeclarationKind,
        typesOnly: Boolean = false,
    ): String? = when {
        typesOnly && !declarationKind.isType() -> null
        !declarationName.endsWith(suffix) -> "$role must end with $suffix: $declarationName"
        else -> null
    }

    /**
     * Capitalised feature segment: `editor` becomes `Editor`. A hyphenated directory
     * (`features/ai-studio`) becomes `AiStudio`, so the display name follows the module name
     * rather than the flattened package segment.
     */
    internal fun featureName(featureSegment: String, projectPath: String? = null): String =
        featureNameFromPath(projectPath) ?: featureSegment.replaceFirstChar { it.uppercaseChar() }

    internal fun featureNameFromPath(projectPath: String?): String? =
        projectPath
            ?.replace('\\', '/')
            ?.let { featureDirectory.find(it)?.groupValues?.get(2) }
            ?.split('-')
            ?.filter { it.isNotEmpty() }
            ?.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
            ?.takeIf { it.isNotEmpty() }

    /** Matches the feature directory in an absolute or repo-relative source path. */
    private val featureDirectory = Regex("""(^|/)features/(?:engines/)?([^/]+)/""")

    /** Segments of `...heartbeat.features.<feature>.<role>`; `null` outside a feature. */
    internal fun featurePath(packageName: String): List<String>? {
        val prefix = "$FEATURE_PACKAGE."
        if (!packageName.startsWith(prefix)) {
            return null
        }
        val segments = packageName.removePrefix(prefix).split(".")
        return if (segments.size < 2) null else segments
    }

    /**
     * True for the feature `api` role and its subpackages (`api.model`, `api.service`): the whole
     * public surface of a feature, not only the package that ends with `.api`.
     */
    internal fun isApiPackage(packageName: String): Boolean =
        featurePath(packageName)?.getOrNull(1) == "api"

    private fun DeclarationKind.isType(): Boolean = this == DeclarationKind.CLASS ||
        this == DeclarationKind.INTERFACE ||
        this == DeclarationKind.OBJECT
}


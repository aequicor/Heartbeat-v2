import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.architecture.KoArchitectureCreator.assertArchitecture
import com.lemonappdev.konsist.api.architecture.Layer
import com.lemonappdev.konsist.api.declaration.KoBaseDeclaration
import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
import com.lemonappdev.konsist.api.declaration.KoImportDeclaration
import com.lemonappdev.konsist.api.declaration.KoInterfaceDeclaration
import com.lemonappdev.konsist.api.declaration.KoObjectDeclaration
import com.lemonappdev.konsist.api.declaration.KoPackageDeclaration
import com.lemonappdev.konsist.api.provider.KoAnnotationProvider
import com.lemonappdev.konsist.api.provider.KoNameProvider
import com.lemonappdev.konsist.api.provider.modifier.KoModifierProvider
import com.lemonappdev.konsist.api.provider.modifier.KoVisibilityModifierProvider
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Assert
import org.junit.Test

/**
 * Konsist architecture tests for the feature-first structure from
 * `docs/specs/architecture.md`.
 *
 * They read production sources of every feature and Design System module.
 * Module-level dependency direction and framework bans stay in the
 * `heartbeat-architecture-check` Gradle gate; these tests add the source-level
 * checks that Gradle cannot express: the naming standard, contract/implementation
 * matching and intra-module layer direction.
 */
class ArchitectureTest {

    private val rootPackage = "io.github.aequicor.heartbeat"

    /** Framework groups that would make the portable token contract renderer-specific. */
    private val composeImportPrefixes = listOf("androidx.compose", "org.jetbrains.compose")

    private val featurePrefix = "$rootPackage.features"

    /** Production sources of all feature modules; the test runs with workingDir = repo root. */
    private val featureScope = Konsist.scopeFromProduction(moduleName = ":features..").also {
        require(it.files.isNotEmpty()) { "No production Kotlin files found in features" }
    }

    /** Production sources of the Design System modules. */
    private val designSystemScope = Konsist.scopeFromProduction(moduleName = ":designsystem..").also {
        require(it.files.isNotEmpty()) { "No production Kotlin files found in the designsystem" }
    }

    /** Production sources of the infrastructure modules; `shell` may stay empty. */
    private val infrastructureScope = Konsist.scopeFromProduction(moduleName = ":core..")

    private val storageScope = Konsist.scopeFromProduction(moduleName = ":storage..")

    private val diScope = Konsist.scopeFromProduction(moduleName = ":di..")

    private val shellScope = Konsist.scopeFromProduction(moduleName = ":shell..")

    private val navigationScope = Konsist.scopeFromProduction(moduleName = ":navigation..")

    private val platformScope = Konsist.scopeFromProduction(moduleName = ":platform..")

    /** Matches `...features.<any feature>.<role>` and its subpackages. */
    private fun rolePattern(role: String): String = "$featurePrefix..$role.."

    @Test
    fun declarationsFollowNamingStandard() {
        Assert.assertEquals(listOf<String>(), namingViolations(featureScope.files))
    }

    @Test
    fun designSystemApiUsesHbPrefix() {
        Assert.assertEquals(listOf<String>(), namingViolations(designSystemScope.files))
    }

    /**
     * HB-ARCH-045: the portable token contract must stay renderer-neutral, so the foundation
     * module cannot import Compose. The module classpath is checked by
     * `heartbeat-architecture-check`; this test catches the import that would pull Compose into
     * the contract even if the dependency is declared under another name.
     */
    @Test
    fun foundationStaysRendererNeutral() {
        val foundationFiles = designSystemScope.files.filter { file ->
            file.projectPath.replace('\\', '/').contains("/designsystem/foundation/")
        }
        Assert.assertTrue("No foundation sources found: $foundationFiles", foundationFiles.isNotEmpty())

        val violations = foundationFiles.flatMap { file ->
            file.imports
                .map { it.name }
                .filter { name -> composeImportPrefixes.any(name::startsWith) }
                .map { name -> "${file.projectPath}: $name" }
        }

        Assert.assertEquals(listOf<String>(), violations)
    }

    @Test
    fun apiContractsArePublic() {
        val violations = featureScope.files
            .map { file -> file to file.packagee?.name.orEmpty() }
            .filter { (_, packageName) -> NamingRules.isApiPackage(packageName) }
            .flatMap { (file, packageName) ->
                file.declarations(includeNested = false, includeLocal = false)
                    .filter { it.kind() != DeclarationKind.OTHER }
                    .mapNotNull { declaration ->
                        val name = declaration.nameOrNull() ?: return@mapNotNull null
                        VisibilityRules.apiContractViolation(
                            packageName = packageName,
                            declarationName = name,
                            isPublic = declaration.isExplicitlyPublic(),
                        )?.let { "${file.projectPath}: $it" }
                    }
            }

        Assert.assertEquals(listOf<String>(), violations)
    }

    @Test
    fun modulePackagesMatchTheGradleModule() {
        val files = featureScope.files + designSystemScope.files + infrastructureScope.files +
            storageScope.files + diScope.files + shellScope.files + navigationScope.files +
            platformScope.files
        val paths = files.map { it.projectPath.replace('\\', '/') }
        // The rule derives the module from the path, so a path without the `/src/` part, or a
        // path that does not start at the repository directory, would silently disable the check.
        Assert.assertTrue(
            "Expected repo-relative source paths: ${paths.take(3)}",
            paths.all { it.contains("/src/") },
        )

        val violations = files.mapNotNull { file ->
            ModulePackageRules.violation(file.projectPath, file.packagee?.name.orEmpty())
                ?.let { "${file.projectPath}: $it" }
        }

        Assert.assertEquals(listOf<String>(), violations)
    }

    @Test
    fun featureUiUsesSemanticTokensInsteadOfRawValues() {
        val uiFiles = featureScope.files.filter { file ->
            file.projectPath.replace('\\', '/').contains("/ui/")
        }
        Assert.assertTrue("No feature UI sources found: $uiFiles", uiFiles.isNotEmpty())

        val violations = uiFiles.flatMap { file -> TokenUsageRules.violations(file.projectPath, file.text) }

        Assert.assertEquals(listOf<String>(), violations)
    }

    @Test
    fun implementationDetailsAreInternal() {
        Assert.assertEquals(listOf<String>(), visibilityViolations(featureScope.files))
    }

    @Test
    fun nestedActionAndEffectMembersAreNotContracts() {
        val actionFile = featureScope.files.single { it.projectPath.endsWith("EditorAction.kt") }
        val apiPackage = "$featurePrefix.editor.api"
        val nested = actionFile.classes(includeNested = true, includeLocal = false)
            .map { it.name }
            .filter { it != "EditorAction" }

        Assert.assertTrue("Nested action members are parsed: $nested", "TitleChanged" in nested)
        nested.forEach { name ->
            Assert.assertNotNull(
                "Nested $name must not pass the api contract rule",
                NamingRules.violation(apiPackage, DeclarationKind.CLASS, name),
            )
        }
        Assert.assertEquals(listOf<String>(), namingViolations(listOf(actionFile)))
    }

    @Test
    fun defaultImplementationImplementsSameNamedContract() {
        featureScope.classesAndObjects(includeNested = false, includeLocal = false)
            .filter { it.name.startsWith("Default") }
            .assertTrue { implementation ->
                implementation.parentInterfaces(indirectParents = true).any { parent ->
                    parent.sourceDeclaration
                        ?.asInterfaceDeclaration()
                        ?.name == implementation.name.removePrefix("Default")
                }
            }
    }

    @Test
    fun suffixedImplementationsMatchTheirContracts() {
        featureScope.classesAndObjects(includeNested = false, includeLocal = false)
            .filter { it.name.endsWith("Impl") }
            .assertTrue { implementation ->
                implementation.parentInterfaces(indirectParents = true).any { parent ->
                    NamingRules.matchesImplementation(implementation.name, parent.name)
                }
            }
    }

    @Test
    fun featureLayersFollowImportDirection() {
        val adapter = Konsist.scopeFromProduction(moduleName = ":features:engines:acp..")
        val studio = Konsist.scopeFromProduction(moduleName = ":features:ai-studio..")
        val engineSettings = Konsist.scopeFromProduction(moduleName = ":features:ai-engine-facade:settings..")
        val mcp = Konsist.scopeFromProduction(moduleName = ":features:mcp..")
        val skillBuilder = Konsist.scopeFromProduction(moduleName = ":features:skill-builder..")
        (featureScope - adapter - studio - engineSettings - mcp - skillBuilder).assertArchitecture {
            val api = Layer("API", rolePattern("api"))
            val domain = Layer("Domain", rolePattern("domain"))
            val data = Layer("Data", rolePattern("data"))
            val presentation = Layer("Presentation", rolePattern("presentation"))
            val di = Layer("DI", rolePattern("di"))
            val component = Layer("Component", rolePattern("component"))
            val ui = Layer("UI", rolePattern("ui"))

            api.dependsOnNothing()
            domain.dependsOnNothing()
            data.dependsOn(domain)
            presentation.dependsOn(domain, api)
            di.dependsOn(api, domain, presentation)
            component.dependsOn(api)
            ui.dependsOn(api, component)
        }
    }

    @Test
    fun skillBuilderUsesItsOwnStoreContracts() {
        val wizard = Konsist.scopeFromProduction(moduleName = ":features:skill-builder..")
        require(wizard.files.isNotEmpty())
        wizard.assertArchitecture {
            val api = Layer("API", rolePattern("api"))
            val models = Layer("Immutable models", rolePattern("domain.model"))
            val contracts = Layer("Data source contracts", rolePattern("domain.datasource"))
            val utilities = Layer("Domain utilities", rolePattern("domain.util"))
            val interactor = Layer("Interactors", rolePattern("domain.interactor"))
            val data = Layer("Data", rolePattern("data"))
            val presentation = Layer("Presentation", rolePattern("presentation"))
            val di = Layer("DI", rolePattern("di"))
            val component = Layer("Component", rolePattern("component"))
            val ui = Layer("UI", rolePattern("ui"))

            api.dependsOnNothing()
            models.dependsOnNothing()
            utilities.dependsOnNothing()
            contracts.dependsOn(api, models)
            interactor.dependsOn(models, contracts, utilities)
            data.dependsOn(api, models, contracts, utilities)
            presentation.dependsOn(api, models, contracts, interactor, utilities)
            di.dependsOn(api, data, contracts, presentation, interactor)
            component.dependsOn(api, presentation)
            ui.dependsOn(api, component, presentation, models)
        }
    }

    @Test
    fun mcpWizardUsesItsOwnStoreContracts() {
        Konsist.scopeFromProduction(moduleName = ":features:mcp..").assertArchitecture {
            val api = Layer("API", rolePattern("api"))
            val domain = Layer("Domain", rolePattern("domain"))
            val data = Layer("Data", rolePattern("data"))
            val presentation = Layer("Presentation", rolePattern("presentation"))
            val di = Layer("DI", rolePattern("di"))
            val component = Layer("Component", rolePattern("component"))
            val ui = Layer("UI", rolePattern("ui"))

            api.dependsOnNothing()
            domain.dependsOnNothing()
            data.dependsOn(domain, api)
            presentation.dependsOn(domain, api)
            di.dependsOn(api, domain, data, presentation)
            component.dependsOn(api, presentation)
            ui.dependsOn(api, component, presentation)
        }
    }

    @Test
    fun featureAdaptersUseTheirOwnImplContracts() {
        val studio = Konsist.scopeFromProduction(moduleName = ":features:ai-studio..")
        val engineSettings = Konsist.scopeFromProduction(moduleName = ":features:ai-engine-facade:settings..")
        (studio + engineSettings).assertArchitecture {
            val api = Layer("API", rolePattern("api"))
            val domainModel = Layer("Domain model", rolePattern("domain.model"))
            val domainUtilities = Layer("Domain utilities", rolePattern("domain.util"))
            val domainException = Layer("Domain exception", rolePattern("domain.exception"))
            val dataSourceContract = Layer("Data source contract", rolePattern("domain.datasource"))
            val repositoryContract = Layer("Repository", rolePattern("domain.repository"))
            val interactor = Layer("Interactor", rolePattern("domain.interactor"))
            val useCase = Layer("Use case", rolePattern("domain.usecase"))
            // Storage helpers cross the DAO/data-source boundary. Check those imports separately below.
            val data = Layer("Data", rolePattern("data"))
            val presentation = Layer("Presentation", rolePattern("presentation"))
            // UI-scoped Metro bindings live under ui.di and are part of the UI layer.
            val studioDi = Layer("Studio DI", "$featurePrefix.aistudio.di..")
            val settingsDi = Layer("Engine settings DI", "$featurePrefix.aienginefacade.di..")
            val component = Layer("Component", rolePattern("component"))
            val ui = Layer("UI", rolePattern("ui"))

            api.dependsOnNothing()
            domainModel.dependsOn(api, domainUtilities)
            domainException.dependsOnNothing()
            domainUtilities.dependsOnNothing()
            dataSourceContract.dependsOn(api, domainModel, domainException)
            repositoryContract.dependsOn(domainModel, dataSourceContract)
            interactor.dependsOn(
                api, domainModel, domainException, repositoryContract, dataSourceContract, domainUtilities, useCase,
            )
            useCase.dependsOn(
                api, domainModel, domainException, repositoryContract, dataSourceContract, domainUtilities,
            )
            data.dependsOn(
                api, domainModel, domainException, dataSourceContract, domainUtilities, useCase, presentation,
            )
            presentation.dependsOn(api, domainModel, domainException, domainUtilities, interactor, useCase)
            studioDi.dependsOn(
                api, domainModel, repositoryContract, interactor, useCase, data, presentation, dataSourceContract,
            )
            settingsDi.dependsOn(api, domainModel, interactor, data, presentation, dataSourceContract)
            component.dependsOn(api, presentation)
            ui.dependsOn(api, component, presentation)
        }
    }

    @Test
    fun adapterDataImportsStayWithinTheirRoles() {
        val features = setOf("aistudio", "aienginefacade")
        val violations = featureScope.files.flatMap { file ->
            val parts = NamingRules.featurePath(file.packagee?.name.orEmpty()).orEmpty()
            if (parts.firstOrNull() !in features || parts.getOrNull(1) != "data") return@flatMap listOf()
            val role = parts.drop(1).joinToString(".")
            if (!AdapterDataRules.isKnown(role)) return@flatMap listOf("$role is not a registered data role")
            val prefix = "$featurePrefix.${parts.first()}."
            file.imports.map { it.name }
                .filter { it.startsWith(prefix) && !AdapterDataRules.allows(role, it.removePrefix(prefix)) }
                .map { "${file.projectPath} cannot import $it" }
        }
        Assert.assertEquals(listOf<String>(), violations)
    }

    @Test
    fun dataAdaptersCannotCallStoresOrUseCases() {
        Assert.assertTrue(AdapterDataRules.allows("data.dao", "data.dto.ChatMessageBodyDto"))
        Assert.assertTrue(AdapterDataRules.allows("data.datasource", "domain.datasource.ChatHistoryDataSource"))
        Assert.assertFalse(AdapterDataRules.allows("data.datasource", "presentation.chat.AiStudioStore"))
        Assert.assertFalse(AdapterDataRules.allows("data.datasource", "domain.usecase.ReadSubagentHistoryUseCase"))
        Assert.assertFalse(AdapterDataRules.allows("data.dao", "data.datasource.ChatHistoryDataSourceImpl"))
        Assert.assertFalse(AdapterDataRules.allows("data.unclassified", "domain.model.Chat"))
    }

    @Test
    fun aiStudioApiExposesRoutesAndCrossFeatureCatalog() {
        val api = Konsist.scopeFromProduction(moduleName = ":features:ai-studio:api")
        val contracts = api.files.flatMap { file ->
            file.declarations(includeNested = false, includeLocal = false)
                .filterNot { it is KoImportDeclaration || it is KoPackageDeclaration }
                .map { it.nameOrNull() to it.kind() }
        }
        Assert.assertEquals(
            listOf(
                "AiStudioRoutes" to DeclarationKind.OBJECT,
                "StudioLocalProjectCatalog" to DeclarationKind.INTERFACE,
            ),
            contracts.sortedBy { it.first },
        )
    }

    @Test
    fun acpAdapterImplementsEngineApiInDataLayer() {
        val adapter = Konsist.scopeFromProduction(moduleName = ":features:engines:acp..")
        val engine = Konsist.scopeFromProduction(moduleName = ":features:ai-engine:api")
        (adapter + engine).assertArchitecture {
            val api = Layer("AI Engine API", "$featurePrefix.aiengine.api..")
            val acpApi = Layer("ACP API", "$featurePrefix.acp.api..")
            val data = Layer("ACP adapter", "$featurePrefix.acp.data..")
            val di = Layer("ACP DI", "$featurePrefix.acp.di..")
            di.dependsOn(api, acpApi, data)
            api.dependsOnNothing()
            acpApi.dependsOn(api)
            data.dependsOn(api, acpApi)
        }
    }

    private fun namingViolations(files: List<KoFileDeclaration>): List<String> =
        declarationViolations(files) { declaration ->
            NamingRules.violation(
                packageName = declaration.packageName,
                declarationKind = declaration.kind,
                declarationName = declaration.name,
                isPublic = declaration.isPublic,
                annotations = declaration.annotations,
                projectPath = declaration.projectPath,
            )
        }

    private fun visibilityViolations(files: List<KoFileDeclaration>): List<String> =
        declarationViolations(files) { declaration ->
            VisibilityRules.violation(
                packageName = declaration.packageName,
                declarationName = declaration.name,
                isPublic = declaration.isPublic,
                declarationKind = declaration.kind,
                annotations = declaration.annotations,
                modifiers = declaration.modifiers,
                projectPath = declaration.projectPath,
            )
        }

    private fun declarationViolations(
        files: List<KoFileDeclaration>,
        rule: (DeclarationInfo) -> String?,
    ): List<String> = files.flatMap { file ->
        val packageName = file.packagee?.name.orEmpty()
        file.declarations(includeNested = false, includeLocal = false).mapNotNull { declaration ->
            // Imports and the package directive are declarations for Konsist too.
            val kind = declaration.kind()
            if (kind == DeclarationKind.OTHER) return@mapNotNull null
            val name = declaration.nameOrNull() ?: return@mapNotNull null
            rule(
                DeclarationInfo(
                    packageName = packageName,
                    projectPath = file.projectPath,
                    kind = kind,
                    name = name,
                    isPublic = declaration.isPublicOrDefault(),
                    annotations = declaration.annotationNames(),
                    modifiers = declaration.modifierNames(),
                ),
            )?.let { "${file.projectPath}: $it" }
        }
    }

    private data class DeclarationInfo(
        val packageName: String,
        val projectPath: String,
        val kind: DeclarationKind,
        val name: String,
        val isPublic: Boolean,
        val annotations: List<String>,
        val modifiers: List<String>,
    )

    private fun KoBaseDeclaration.kind(): DeclarationKind = when (this) {
        is KoInterfaceDeclaration -> DeclarationKind.INTERFACE
        is KoObjectDeclaration -> DeclarationKind.OBJECT
        is KoClassDeclaration -> DeclarationKind.CLASS
        is KoFunctionDeclaration -> DeclarationKind.FUNCTION
        else -> DeclarationKind.OTHER
    }

    private fun KoBaseDeclaration.nameOrNull(): String? = (this as? KoNameProvider)?.name

    /** Modifier names such as `DATA`, `SEALED`, `ENUM` and `VALUE` that define a model role. */
    private fun KoBaseDeclaration.modifierNames(): List<String> =
        (this as? KoModifierProvider)?.modifiers?.map { it.name }.orEmpty()

    private fun KoBaseDeclaration.annotationNames(): List<String> = when (this) {
        is KoAnnotationProvider -> {
            // Metro `@Inject` often sits on the constructor (`class X @Inject constructor()`),
            // so constructor annotations are part of the DI boundary as well.
            val constructorAnnotations = (this as? KoClassDeclaration)
                ?.primaryConstructor
                ?.annotations
                ?.map { it.name }
                .orEmpty()
            annotations.map { it.name } + constructorAnnotations
        }

        else -> listOf()
    }

    private fun KoBaseDeclaration.isPublicOrDefault(): Boolean = when (this) {
        is KoVisibilityModifierProvider ->
            !hasInternalModifier && !hasPrivateModifier && !hasProtectedModifier

        else -> true
    }

    private fun KoBaseDeclaration.isExplicitlyPublic(): Boolean =
        (this as? KoVisibilityModifierProvider)?.hasPublicModifier == true
}

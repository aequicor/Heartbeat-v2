package io.github.aequicor.heartbeat.uikitsandbox.harness

import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrap
import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrapLoader
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitInitial
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitParamValue
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryException
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import java.nio.file.Files
import java.nio.file.Path

data class UiKitViolation(
    val rule: String,
    val detail: String,
) {
    override fun toString(): String = "[$rule] $detail"
}

/**
 * The `verifyUiKit` gate.
 *
 * Validation is intentionally strict: a registry entry exists only when it has a docs page, a port
 * brief, tests, typed initial parameters and a preview. The gate also protects the two boundaries
 * that a screenshot cannot show: raw colors and magic dp outside the token file, and any import of
 * the production stack.
 */
object UiKitVerifier {

    private val knownStates = setOf(
        "default",
        "hover",
        "press",
        "focus",
        "selected",
        "disabled",
        "loading",
        "error",
        "empty",
        "expanded",
        "muted",
    )

    private val referenceHeadings = listOf(
        "## Source",
        "## License",
        "## Parity scope",
        "## Metrics",
        "## States",
        "## Keyboard and accessibility",
        "## Motion",
        "## Desktop behavior",
        "## Deviations",
    )

    private val idPattern = Regex("^[a-z0-9]+(?:-[a-z0-9]+)*$")
    private val isoDate = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val rawColor = Regex("""Color\(\s*0x|Color\.(Red|Blue|Green|Yellow|Black|White|Gray|LightGray|DarkGray|Magenta|Cyan)\b""")
    private val rawDp = Regex("""(?<![\w.])\d+(?:\.\d+)?\.dp\b""")
    private val rawSp = Regex("""(?<![\w.])\d+(?:\.\d+)?\.sp\b""")
    private val importPattern = Regex("""(?m)^\s*import\s+([\w.]+)""")

    fun verify(repoRoot: Path): List<UiKitViolation> {
        val violations = mutableListOf<UiKitViolation>()
        val registry = try {
            UiKitRegistryLoader.loadFromFile(UiKitFiles.registry(repoRoot), UiKitFiles.snippets(repoRoot))
        } catch (error: UiKitRegistryException) {
            return listOf(UiKitViolation("registry", error.message.orEmpty()))
        } catch (error: Exception) {
            return listOf(UiKitViolation("registry", "cannot read the registry: ${error.message}"))
        }

        verifySections(registry, violations)
        verifyInitialLaunch(repoRoot, registry, violations)
        registry.entries.forEach { entry ->
            verifyEntry(repoRoot, registry, entry, violations)
        }
        verifyDocs(repoRoot, registry, violations)
        verifyOrphans(repoRoot, registry, violations)
        verifySnippets(repoRoot, registry, violations)
        verifyPreviewCoverage(repoRoot, registry, violations)
        verifyTokens(repoRoot, violations)
        verifyIsolation(repoRoot, violations)
        return violations
    }

    private fun verifySections(registry: UiKitRegistry, violations: MutableList<UiKitViolation>) {
        if (registry.version < 1) violations += UiKitViolation("registry.version", "version must be positive")
        if (!isoDate.matches(registry.updatedAt)) {
            violations += UiKitViolation("registry.updated_at", "'${registry.updatedAt}' is not an ISO date")
        }
        if (registry.sections.map { it.section } != UiKitSection.entries) {
            violations += UiKitViolation(
                "registry.sections",
                "sections must be exactly ${UiKitSection.ids.joinToString()} in order",
            )
        }
        registry.sections.forEach { spec ->
            if (spec.title != spec.section.title) {
                violations += UiKitViolation("registry.sections", "${spec.section.id}: title drift")
            }
            if (spec.description != spec.section.description) {
                violations += UiKitViolation("registry.sections", "${spec.section.id}: description drift")
            }
            if (registry.count(spec.section) == 0) {
                violations += UiKitViolation("registry.sections", "${spec.section.id}: no entries")
            }
        }
    }

    private fun verifyInitialLaunch(
        repoRoot: Path,
        registry: UiKitRegistry,
        violations: MutableList<UiKitViolation>,
    ) {
        val bootstrap = UiKitBootstrapLoader.load(
            initial = UiKitInitial.launch,
            registryProvider = { registry },
            environment = emptyMap(),
            properties = emptyMap(),
        )
        val ready = bootstrap as? UiKitBootstrap.Ready
        if (ready == null) {
            val failed = bootstrap as UiKitBootstrap.Failed
            violations += UiKitViolation(
                "launch.initial",
                "UiKitInitial.launch does not resolve: ${failed.title} — ${failed.detail}",
            )
            return
        }
        if (ready.entry.route != UiKitInitial.launch.route) {
            violations += UiKitViolation("launch.initial", "the resolved route differs from UiKitInitial.launch")
        }
        if (ready.state != UiKitInitial.launch.state) {
            violations += UiKitViolation("launch.initial", "the resolved state differs from UiKitInitial.launch")
        }
        UiKitInitial.launch.params.forEach { (name, value) ->
            val declared = ready.entry.initialParams[name]
            if (declared == null) {
                violations += UiKitViolation(
                    "launch.initial",
                    "parameter '$name' of UiKitInitial.launch is absent from the registry entry",
                )
            } else if (declared.type != value.type) {
                violations += UiKitViolation(
                    "launch.initial",
                    "parameter '$name' is ${value.type} in code and ${declared.type} in the registry",
                )
            }
        }
        if (UiKitFiles.repoRoot(repoRoot) != repoRoot.toAbsolutePath().normalize()) {
            violations += UiKitViolation("files.repo", "repoRoot is not the repository root")
        }
    }

    private fun verifyEntry(
        repoRoot: Path,
        registry: UiKitRegistry,
        entry: UiKitEntry,
        violations: MutableList<UiKitViolation>,
    ) {
        fun fail(rule: String, detail: String) {
            violations += UiKitViolation("entry.${entry.id}.$rule", detail)
        }

        if (!idPattern.matches(entry.id)) fail("id", "'${entry.id}' is not kebab-case")
        if (entry.title.isBlank()) fail("title", "title is blank")
        if (entry.summary.isBlank()) fail("summary", "summary is blank")
        if (entry.categories.isEmpty()) fail("categories", "at least one category is required")
        if (entry.tags.isEmpty()) fail("tags", "at least one tag is required")
        if (entry.source.name.isBlank()) fail("source", "source name is blank")
        if (!entry.source.url.startsWith("http")) fail("source", "source url must start with http")
        if (entry.source.license.isBlank() || entry.source.license == "TBD") {
            fail("license", "a concrete license is required")
        }
        if (!isoDate.matches(entry.source.accessedAt)) {
            fail("accessed_at", "'${entry.source.accessedAt}' is not an ISO date")
        }
        if (entry.files.isEmpty()) fail("files", "at least one source file is required")
        entry.files.forEach { relative ->
            if (!Files.exists(repoRoot.resolve(relative))) fail("files", "missing file '$relative'")
        }
        if (entry.tests.isEmpty()) fail("tests", "at least one test is required")
        entry.tests.forEach { relative ->
            if (!relative.substringAfterLast('/').endsWith("Test.kt")) {
                fail("tests", "'$relative' is not a *Test.kt file")
            }
            if (!Files.exists(repoRoot.resolve(relative))) fail("tests", "missing test '$relative'")
        }
        if (entry.states.isEmpty()) fail("states", "at least one state is required")
        if (entry.states.distinct().size != entry.states.size) fail("states", "states contain duplicates")
        val unknown = entry.states.filterNot { it in knownStates }
        if (unknown.isNotEmpty()) fail("states", "unknown states: ${unknown.joinToString()}")
        if (entry.defaultState !in entry.states) {
            fail("default_state", "'${entry.defaultState}' is not in states")
        }
        if (entry.initialParams.isEmpty()) fail("initial_params", "at least one typed parameter is required")
        entry.initialParams.forEach { (name, value) ->
            if (name.isBlank()) fail("initial_params", "a parameter has a blank name")
            if (value.display.isBlank()) fail("initial_params", "parameter '$name' has a blank value")
        }
        if (entry.api.isEmpty()) fail("api", "the API table is empty")
        if (entry.anatomy.isEmpty()) fail("anatomy", "anatomy is empty")
        if (entry.metrics.isEmpty()) fail("metrics", "metrics are empty")
        if (entry.whenToUse.isEmpty()) fail("when_to_use", "when_to_use is empty")
        if (entry.whenNotToUse.isEmpty()) fail("when_not_to_use", "when_not_to_use is empty")
        if (entry.keyboard.isEmpty()) fail("keyboard", "keyboard notes are empty")
        if (entry.accessibility.isEmpty()) fail("accessibility", "accessibility notes are empty")
        if (entry.motion.isEmpty()) fail("motion", "motion notes are empty")
        if (entry.desktop.isEmpty()) fail("desktop", "desktop notes are empty")
        if (entry.deviations.isEmpty()) fail("deviations", "deviations must be explicit")
        if (entry.changelog.isEmpty()) fail("changelog", "changelog is empty")
        entry.changelog.forEach { change ->
            if (!isoDate.matches(change.date)) fail("changelog", "'${change.date}' is not an ISO date")
            if (change.note.isBlank()) fail("changelog", "a changelog note is blank")
        }
        if (entry.examples.isEmpty()) fail("examples", "at least one code example is required")
        entry.examples.forEach { example ->
            if (example.code.isBlank()) fail("examples", "'${example.path}' is empty")
            if (!Files.exists(UiKitFiles.snippets(repoRoot).resolve(example.path))) {
                fail("examples", "missing snippet '${example.path}'")
            }
        }
        if (entry.previewHeight !in 120..2000) {
            fail("preview_height", "${entry.previewHeight} is outside 120..2000")
        }
        if (entry.id !in registry.entries.map { it.id }) fail("registry", "entry is not registered")
        if (entry.initialParams.values.any { it is UiKitParamValue.Text && it.value == "TBD" }) {
            fail("initial_params", "a scaffold placeholder is still present")
        }
        if (entry.summary.contains("TODO") || entry.api.any { it.signature.contains("TODO") }) {
            fail("scaffold", "the entry still contains a scaffold TODO")
        }
        verifyReference(repoRoot, entry, ::fail)
    }

    private fun verifyReference(
        repoRoot: Path,
        entry: UiKitEntry,
        fail: (String, String) -> Unit,
    ) {
        val file = UiKitFiles.references(repoRoot).resolve("${entry.id}.md")
        if (!Files.exists(file)) {
            fail("reference", "missing references/${entry.id}.md")
            return
        }
        val text = Files.readString(file)
        referenceHeadings.forEach { heading ->
            val index = text.indexOf(heading)
            if (index < 0) {
                fail("reference", "references/${entry.id}.md is missing '$heading'")
                return@forEach
            }
            val body = text.substring(index + heading.length)
                .substringBefore("\n## ")
                .trim()
            if (body.length < 20) {
                fail("reference", "references/${entry.id}.md has an empty '$heading'")
            }
        }
    }

    private fun verifyDocs(
        repoRoot: Path,
        registry: UiKitRegistry,
        violations: MutableList<UiKitViolation>,
    ) {
        val expected = mutableSetOf<Path>()
        registry.entries.forEach { entry ->
            val file = UiKitFiles.docs(repoRoot)
                .resolve(entry.section.docsDirectory)
                .resolve("${entry.id}.md")
            expected.add(file.toAbsolutePath().normalize())
            if (!Files.exists(file)) {
                violations += UiKitViolation(
                    "docs.missing",
                    "missing docs/${entry.section.id}/${entry.id}.md; run :uikit_sandbox:generateUiKitDocs",
                )
                return@forEach
            }
            val actual = Files.readString(file).replace("\r\n", "\n")
            val wanted = UiKitDocsGenerator.markdown(registry, entry)
            if (actual != wanted) {
                violations += UiKitViolation(
                    "docs.stale",
                    "docs/${entry.section.id}/${entry.id}.md is stale; run :uikit_sandbox:generateUiKitDocs",
                )
            }
        }
        val docs = UiKitFiles.docs(repoRoot)
        if (Files.exists(docs)) {
            Files.walk(docs).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".md") }
                    .filter { it.fileName.toString() != "README.md" }
                    .forEach { file ->
                        if (file.toAbsolutePath().normalize() !in expected) {
                            violations += UiKitViolation(
                                "docs.orphan",
                                "docs page '${repoRoot.relativize(file)}' has no registry entry",
                            )
                        }
                    }
            }
        }
    }

    private fun verifyOrphans(
        repoRoot: Path,
        registry: UiKitRegistry,
        violations: MutableList<UiKitViolation>,
    ) {
        val references = UiKitFiles.references(repoRoot)
        if (!Files.exists(references)) {
            violations += UiKitViolation("references.missing", "uikit_sandbox/references does not exist")
            return
        }
        val expected = registry.entries.map { "${it.id}.md" }.toSet()
        Files.list(references).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".md") }
                .forEach { file ->
                    val name = file.fileName.toString()
                    if (name != "README.md" && name !in expected) {
                        violations += UiKitViolation(
                            "references.orphan",
                            "references/$name has no registry entry",
                        )
                    }
                }
        }
    }

    private fun verifySnippets(
        repoRoot: Path,
        registry: UiKitRegistry,
        violations: MutableList<UiKitViolation>,
    ) {
        val expected = registry.entries.flatMap { entry -> entry.examples.map { it.path } }.toSet()
        val snippets = UiKitFiles.snippets(repoRoot)
        if (!Files.exists(snippets)) {
            violations += UiKitViolation("snippets.missing", "uikit_sandbox/snippets does not exist")
            return
        }
        Files.walk(snippets).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".kt") }
                .forEach { file ->
                    val relative = snippets.relativize(file).toString().replace('\\', '/')
                    if (relative !in expected) {
                        violations += UiKitViolation("snippets.orphan", "snippet '$relative' is not referenced")
                    }
                }
        }
    }

    private fun verifyPreviewCoverage(
        repoRoot: Path,
        registry: UiKitRegistry,
        violations: MutableList<UiKitViolation>,
    ) {
        val file = UiKitFiles.mainSources(repoRoot).resolve("preview/UiKitPreviewHost.kt")
        if (!Files.exists(file)) {
            violations += UiKitViolation("preview", "UiKitPreviewHost.kt is missing")
            return
        }
        val text = Files.readString(file)
        registry.entries.forEach { entry ->
            if (!text.contains("\"${entry.id}\" ->")) {
                violations += UiKitViolation(
                    "preview.missing",
                    "no preview branch for '${entry.id}' in UiKitPreviewHost.kt",
                )
            }
        }
    }

    private fun verifyTokens(repoRoot: Path, violations: MutableList<UiKitViolation>) {
        UiKitFiles.kitSources(repoRoot).forEach { file ->
            if (file.fileName.toString() == "KitTokens.kt") return@forEach
            val text = Files.readString(file)
            val relative = repoRoot.relativize(file).toString().replace('\\', '/')
            rawColor.findAll(text).forEach { match ->
                violations += UiKitViolation(
                    "tokens.color",
                    "$relative:${lineOf(text, match.range.first)} uses '${match.value}'; use HbTheme.colors",
                )
            }
            rawDp.findAll(text).forEach { match ->
                violations += UiKitViolation(
                    "tokens.dp",
                    "$relative:${lineOf(text, match.range.first)} uses '${match.value}'; " +
                        "add a named value to KitTokens.kt",
                )
            }
            rawSp.findAll(text).forEach { match ->
                violations += UiKitViolation(
                    "tokens.sp",
                    "$relative:${lineOf(text, match.range.first)} uses '${match.value}'; use HbTypography",
                )
            }
        }
    }

    private fun verifyIsolation(repoRoot: Path, violations: MutableList<UiKitViolation>) {
        val buildFile = UiKitFiles.module(repoRoot).resolve("build.gradle.kts")
        val buildText = Files.readString(buildFile)
        listOf(":features", ":platform", ":shell", ":navigation", ":storage", ":di:").forEach { forbidden ->
            if (buildText.contains("\"$forbidden")) {
                violations += UiKitViolation(
                    "isolation.dependency",
                    "uikit_sandbox must not depend on '$forbidden'",
                )
            }
        }
        val roots = listOf(
            "com.arkivanov.decompose",
            "dev.zacsweers.metro",
            "io.github.aequicor.heartbeat.features",
            "io.github.aequicor.heartbeat.platform",
            "io.github.aequicor.heartbeat.shell",
            "io.github.aequicor.heartbeat.navigation",
            "io.github.aequicor.heartbeat.storage",
            "io.github.aequicor.heartbeat.di.",
        )
        Files.walk(UiKitFiles.module(repoRoot).resolve("src")).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".kt") }
                .forEach { file ->
                    val text = Files.readString(file)
                    importPattern.findAll(text).forEach { match ->
                        val import = match.groupValues[1]
                        if (roots.any { import == it || import.startsWith("$it.") }) {
                            violations += UiKitViolation(
                                "isolation.import",
                                "${repoRoot.relativize(file)} imports '$import'",
                            )
                        }
                    }
                }
        }
    }

    private fun lineOf(text: String, offset: Int): Int =
        text.take(offset).count { it == '\n' } + 1
}

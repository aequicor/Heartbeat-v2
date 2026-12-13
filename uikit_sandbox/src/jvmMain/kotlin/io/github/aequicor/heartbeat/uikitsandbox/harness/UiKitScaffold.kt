package io.github.aequicor.heartbeat.uikitsandbox.harness

import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

sealed interface UiKitScaffoldResult {

    data class WaitingForReference(
        val reference: Path,
    ) : UiKitScaffoldResult

    data class Created(
        val files: List<Path>,
    ) : UiKitScaffoldResult
}

/**
 * Creates a kit element skeleton, but only after its port brief is complete.
 *
 * The first run writes `references/<id>.md` and stops. Once every required section contains a real
 * answer, the second run creates the Kotlin skeleton, the test, the snippet and the registry entry.
 * The skeleton still contains the `Port brief` sentinel, so `verifyUiKit` keeps failing until the
 * author replaces it.
 */
object UiKitScaffold {

    private val idPattern = Regex("^[a-z0-9]+(?:-[a-z0-9]+)*$")

    fun scaffold(
        repoRoot: Path,
        rawId: String,
        rawSection: String,
        rawTitle: String,
    ): UiKitScaffoldResult {
        val id = rawId.trim()
        require(idPattern.matches(id)) { "id must be kebab-case, for example 'agent-trail'" }
        val section = UiKitSection.fromId(rawSection.trim())
            ?: error("unknown section '$rawSection', expected ${UiKitSection.ids.joinToString()}")
        val title = rawTitle.trim().ifBlank { id.replace('-', ' ').replaceFirstChar { it.uppercase() } }
        val references = UiKitFiles.references(repoRoot)
        Files.createDirectories(references)
        val reference = references.resolve("$id.md")

        if (!Files.exists(reference)) {
            val template = Files.readString(UiKitFiles.templates(repoRoot).resolve("_template.md"))
            Files.writeString(reference, template.replace("<id>", id))
            return UiKitScaffoldResult.WaitingForReference(reference)
        }
        if (!isComplete(Files.readString(reference))) {
            return UiKitScaffoldResult.WaitingForReference(reference)
        }

        val name = id.split('-').joinToString("") { it.replaceFirstChar { char -> char.uppercase() } }
        val kitDirectory = UiKitFiles.mainSources(repoRoot).resolve("kit")
        val testDirectory = UiKitFiles.module(repoRoot).resolve("src/jvmTest/kotlin/io/github/aequicor/heartbeat/uikitsandbox/kit")
        Files.createDirectories(kitDirectory)
        Files.createDirectories(testDirectory)
        val implementation = kitDirectory.resolve("$name.kt")
        val test = testDirectory.resolve("${name}Test.kt")
        val snippet = UiKitFiles.snippets(repoRoot).resolve(id).resolve("basic.kt")
        val created = mutableListOf<Path>()
        if (!Files.exists(implementation)) {
            val packageName = "io.github.aequicor.heartbeat.uikitsandbox.kit"
            Files.writeString(
                implementation,
                """
                |package $packageName
                |
                |import androidx.compose.runtime.Composable
                |
                |// Port brief: references/$id.md
                |@Composable
                |fun $name() {
                |    TODO("Port brief references/$id.md is complete; implement the component and its states.")
                |}
                |
                """.trimMargin(),
            )
            created.add(implementation)
        }
        if (!Files.exists(test)) {
            Files.writeString(
                test,
                """
                |package io.github.aequicor.heartbeat.uikitsandbox.kit
                |
                |import kotlin.test.Test
                |import kotlin.test.assertTrue
                |
                |class ${name}Test {
                |
                |    @Test
                |    fun contractIsImplemented() {
                |        TODO("Cover every state of $id after the component exists.")
                |    }
                |}
                |
                """.trimMargin(),
            )
            created.add(test)
        }
        if (!Files.exists(snippet)) {
            Files.createDirectories(snippet.parent)
            Files.writeString(snippet, "$name()\n")
            created.add(snippet)
        }

        val registryPath = UiKitFiles.registry(repoRoot)
        val registry = UiKitRegistryLoader.loadFromFile(registryPath, UiKitFiles.snippets(repoRoot))
        if (registry.entry(id) == null) {
            Files.writeString(
                registryPath,
                registryEntry(
                    id = id,
                    section = section,
                    title = title,
                    file = repoRoot.relativize(implementation).toString().replace('\\', '/'),
                    test = repoRoot.relativize(test).toString().replace('\\', '/'),
                    today = LocalDate.now().toString(),
                ),
                java.nio.file.StandardOpenOption.APPEND,
            )
        }
        UiKitDocsGenerator.writeAll(repoRoot)
        created.add(UiKitFiles.docs(repoRoot).resolve(section.docsDirectory).resolve("$id.md"))
        return UiKitScaffoldResult.Created(created)
    }

    fun isComplete(reference: String): Boolean = requiredHeadings.all { heading ->
        val index = reference.indexOf(heading)
        if (index < 0) return@all false
        val body = reference.substring(index + heading.length).substringBefore("\n## ").trim()
        body.length >= 40 && !body.contains("TODO", ignoreCase = true)
    }

    private fun registryEntry(
        id: String,
        section: UiKitSection,
        title: String,
        file: String,
        test: String,
        today: String,
    ): String = """
        |  - id: "$id"
        |    section: "${section.id}"
        |    title: "${title.replace("\"", "\\\"")}"
        |    summary: "TODO: сформулируйте назначение элемента $id и его место в каталоге."
        |    status: reference
        |    source:
        |      name: "Scaffolded element"
        |      url: "https://github.com/aequicor/Heartbeat-design"
        |      license: "Review required (see references/$id.md)"
        |      accessed_at: "$today"
        |    categories: ["Scaffolded"]
        |    tags: ["scaffold"]
        |    files:
        |      - "$file"
        |    tests:
        |      - "$test"
        |    states: ["default"]
        |    default_state: default
        |    preview_height: 320
        |    initial_params:
        |      - name: enabled
        |        type: toggle
        |        value: true
        |    api:
        |      - signature: "TODO: $id signature"
        |        description: "TODO: parameter contract"
        |    anatomy:
        |      - "TODO: anatomy"
        |    metrics:
        |      - "TODO: metrics"
        |    when_to_use:
        |      - "TODO: when to use"
        |    when_not_to_use:
        |      - "TODO: when not to use"
        |    keyboard:
        |      - "TODO: keyboard"
        |    accessibility:
        |      - "TODO: accessibility"
        |    motion:
        |      - "TODO: motion"
        |    desktop:
        |      - "TODO: desktop"
        |    deviations:
        |      - "TODO: deviations from the source"
        |    changelog:
        |      - date: "$today"
        |        note: "Scaffolded; implementation is blocked on the port brief."
        |    examples:
        |      - title: "$title"
        |        path: "$id/basic.kt"
        |
        """.trimMargin()

    private val requiredHeadings = listOf(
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
}

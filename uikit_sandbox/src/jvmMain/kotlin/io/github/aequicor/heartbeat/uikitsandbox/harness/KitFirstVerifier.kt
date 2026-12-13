package io.github.aequicor.heartbeat.uikitsandbox.harness

import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import java.nio.file.Files
import java.nio.file.Path

data class UiKitReview(
    val id: String,
    val route: String,
    val docs: String,
    val date: String,
    val reviewer: String,
    val status: String,
    val screenshots: String,
    val headings: Set<String>,
)

/**
 * The `verifyKitFirst` gate.
 *
 * A production integration marks itself with `// uikit-review: <id>`. The marker is a comment, not
 * an import: production must not depend on the catalog. Every marker must point to a complete,
 * approved sandbox review whose route exists in the registry.
 */
object KitFirstVerifier {

    const val Marker = "uikit-review:"

    private val markerPattern = Regex("""uikit-review:\s*([a-z0-9]+(?:-[a-z0-9]+)*)""")
    private val isoDate = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val requiredHeadings = setOf(
        "## Screenshots",
        "## States reviewed",
        "## Docs checked",
        "## Deviations",
        "## Follow-ups",
    )
    private val reviewRoots = listOf(
        "features",
        "shell/ui",
        "designsystem/compose/components",
        "designsystem/compose/desktop",
    )

    fun verify(
        repoRoot: Path,
        registry: UiKitRegistry = UiKitRegistryLoader.loadFromFile(
            UiKitFiles.registry(repoRoot),
            UiKitFiles.snippets(repoRoot),
        ),
    ): List<UiKitViolation> {
        val violations = mutableListOf<UiKitViolation>()
        val reviews = loadReviews(repoRoot, violations)
        verifyReviewFiles(repoRoot, registry, reviews, violations)
        verifyMarkers(repoRoot, reviews, violations)
        verifyProductionIsolation(repoRoot, violations)
        return violations
    }

    fun loadReviews(repoRoot: Path, violations: MutableList<UiKitViolation>): Map<String, UiKitReview> {
        val directory = UiKitFiles.reviews(repoRoot)
        if (!Files.exists(directory)) return emptyMap()
        val files = Files.list(directory).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".md") }
                .filter { it.fileName.toString() != "README.md" }
                .toList()
        }
        return files.mapNotNull { file ->
            val id = file.fileName.toString().removeSuffix(".md")
            parse(id, Files.readString(file), violations)
        }.associateBy { it.id }
    }

    private fun parse(id: String, text: String, violations: MutableList<UiKitViolation>): UiKitReview? {
        val metadata = text.lineSequence()
            .filter { it.startsWith("- ") }
            .mapNotNull { line ->
                val body = line.removePrefix("- ")
                val key = body.substringBefore(':', missingDelimiterValue = "").trim()
                val value = body.substringAfter(':', missingDelimiterValue = "").trim()
                if (key.isEmpty()) null else key to value
            }
            .toMap()
        val headings = text.lineSequence().filter { it.startsWith("## ") }.toSet()
        val missing = requiredHeadings - headings
        if (missing.isNotEmpty()) {
            violations += UiKitViolation("review.$id", "missing headings: ${missing.joinToString()}")
        }
        listOf("route", "docs", "date", "reviewer", "status", "screenshots").forEach { key ->
            if (metadata[key].isNullOrBlank()) {
                violations += UiKitViolation("review.$id", "missing metadata '$key'")
            }
        }
        metadata["date"]?.let { date ->
            if (!isoDate.matches(date)) violations += UiKitViolation("review.$id", "date '$date' is not ISO")
        }
        val status = metadata["status"].orEmpty()
        if (status !in setOf("draft", "approved")) {
            violations += UiKitViolation("review.$id", "status must be draft or approved")
        }
        return UiKitReview(
            id = id,
            route = metadata["route"].orEmpty(),
            docs = metadata["docs"].orEmpty(),
            date = metadata["date"].orEmpty(),
            reviewer = metadata["reviewer"].orEmpty(),
            status = status,
            screenshots = metadata["screenshots"].orEmpty(),
            headings = headings,
        )
    }

    private fun verifyReviewFiles(
        repoRoot: Path,
        registry: UiKitRegistry,
        reviews: Map<String, UiKitReview>,
        violations: MutableList<UiKitViolation>,
    ) {
        reviews.values.forEach { review ->
            val entry = registry.entry(review.route.substringAfter('/', ""))
            if (entry == null || entry.route != review.route) {
                violations += UiKitViolation(
                    "review.${review.id}",
                    "route '${review.route}' does not resolve in the registry",
                )
            }
            if (review.docs.isNotBlank() && !Files.exists(repoRoot.resolve(review.docs))) {
                violations += UiKitViolation("review.${review.id}", "docs '${review.docs}' does not exist")
            }
            requiredHeadings.forEach { heading ->
                val body = reviewBody(repoRoot, review.id, heading)
                if (body.length < 10) {
                    violations += UiKitViolation(
                        "review.${review.id}",
                        "'$heading' needs concrete evidence, not a placeholder",
                    )
                }
            }
        }
    }

    private fun verifyMarkers(
        repoRoot: Path,
        reviews: Map<String, UiKitReview>,
        violations: MutableList<UiKitViolation>,
    ) {
        productionSources(repoRoot).forEach { file ->
            val relative = repoRoot.relativize(file).toString().replace('\\', '/')
            Files.readString(file).lineSequence().forEachIndexed { index, line ->
                markerPattern.findAll(line).forEach { match ->
                    val id = match.groupValues[1]
                    val review = reviews[id]
                    if (review == null) {
                        violations += UiKitViolation(
                            "kit-first",
                            "$relative:${index + 1} references review '$id', but reviews/$id.md is missing",
                        )
                    } else {
                        if (review.status != "approved") {
                            violations += UiKitViolation(
                                "kit-first",
                                "$relative:${index + 1} references review '$id', but it is ${review.status}",
                            )
                        }
                        if (!review.headings.containsAll(requiredHeadings)) {
                            violations += UiKitViolation(
                                "kit-first",
                                "$relative:${index + 1} references an incomplete review '$id'",
                            )
                        }
                    }
                }
            }
        }
    }

    private fun verifyProductionIsolation(repoRoot: Path, violations: MutableList<UiKitViolation>) {
        productionSources(repoRoot).forEach { file ->
            if (Files.readString(file).contains("io.github.aequicor.heartbeat.uikitsandbox")) {
                violations += UiKitViolation(
                    "kit-first.import",
                    "${repoRoot.relativize(file)} imports the sandbox; production must not depend on it",
                )
            }
        }
    }

    private fun reviewBody(repoRoot: Path, id: String, heading: String): String {
        val file = UiKitFiles.reviews(repoRoot).resolve("$id.md")
        if (!Files.exists(file)) return ""
        val text = Files.readString(file)
        val index = text.indexOf(heading)
        if (index < 0) return ""
        return text.substring(index + heading.length)
            .substringBefore("\n## ")
            .trim()
    }

    private fun productionSources(repoRoot: Path): List<Path> = reviewRoots.flatMap { area ->
        val directory = repoRoot.resolve(area)
        if (!Files.exists(directory)) {
            emptyList()
        } else {
            Files.walk(directory).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".kt") }
                    .filter { path ->
                        area == "features" || area == "shell/ui" ||
                            path.toString().replace('\\', '/').contains("/designsystem/compose/components/") ||
                            path.toString().replace('\\', '/').contains("/designsystem/compose/desktop/")
                    }
                    .toList()
            }
        }
    }
}

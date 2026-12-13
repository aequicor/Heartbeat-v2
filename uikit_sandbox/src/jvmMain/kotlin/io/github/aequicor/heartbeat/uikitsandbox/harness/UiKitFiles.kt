package io.github.aequicor.heartbeat.uikitsandbox.harness

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Repository-relative paths owned by the catalog. */
object UiKitFiles {

    const val ModuleDirectory = "uikit_sandbox"

    fun repoRoot(start: Path = Paths.get("").toAbsolutePath()): Path {
        var current: Path? = start.toAbsolutePath().normalize()
        while (current != null) {
            if (Files.exists(current.resolve("settings.gradle.kts"))) return current
            current = current.parent
        }
        error("Cannot find the repository root from $start: settings.gradle.kts is missing")
    }

    fun module(root: Path): Path = root.resolve(ModuleDirectory)

    fun registry(root: Path): Path = module(root).resolve("registry/uikit.yaml")

    fun snippets(root: Path): Path = module(root).resolve("snippets")

    fun docs(root: Path): Path = module(root).resolve("docs")

    fun references(root: Path): Path = module(root).resolve("references")

    fun reviews(root: Path): Path = module(root).resolve("reviews")

    fun templates(root: Path): Path = module(root).resolve("harness/templates")

    fun mainSources(root: Path): Path =
        module(root).resolve("src/jvmMain/kotlin/io/github/aequicor/heartbeat/uikitsandbox")

    fun kitSources(root: Path): List<Path> =
        listOf("kit", "preview", "catalog").flatMap { area ->
            val directory = mainSources(root).resolve(area)
            if (!Files.exists(directory)) {
                emptyList()
            } else {
                Files.walk(directory).use { stream ->
                    stream.filter { Files.isRegularFile(it) && it.toString().endsWith(".kt") }
                        .toList()
                }
            }
        }
}

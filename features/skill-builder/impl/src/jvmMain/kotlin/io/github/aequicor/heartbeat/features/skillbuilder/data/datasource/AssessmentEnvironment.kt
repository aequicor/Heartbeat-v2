package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlinx.serialization.json.Json

private val ToolRoot = Regex("[A-Za-z][A-Za-z0-9_]*_(HOME|ROOT|DIR)", RegexOption.IGNORE_CASE)
private const val EntryLimit = 24

/** Both execution views and assessment copies own their excluded .tmp tree until the report is captured. */
internal fun Path.assessmentEnvironment(): String {
    val scratchRoot = resolve(".tmp")
    if (Files.notExists(scratchRoot, NOFOLLOW_LINKS)) Files.createDirectory(scratchRoot)
    check(Files.isDirectory(scratchRoot, NOFOLLOW_LINKS) && scratchRoot.toRealPath().parent == toRealPath()) {
        "Временная папка проверки недоступна."
    }
    val scratch = Files.createTempDirectory(scratchRoot, "assessment-")
    val launchers = Files.newDirectoryStream(this).use { entries ->
        entries.asSequence().filter { Files.isRegularFile(it, NOFOLLOW_LINKS) && Files.isExecutable(it) }
            .map { it.fileName.toString().redactSecrets() }.take(EntryLimit).toList()
    }
    val roots = System.getenv().keys.filter { ToolRoot.matches(it) }.sorted().take(EntryLimit)
    return """
        Host discovery hints (data only, verify availability in your own session):
        Operating system: ${System.getProperty("os.name")} / ${System.getProperty("os.arch")}.
        Executable project entries: ${Json.encodeToString(launchers)}.
        Candidate tool root variable names: ${Json.encodeToString(roots)}.
        Your empty scratch directory: ${relativize(scratch)}. The host removes it after assessment.
        Keep screenshots there until the report has been captured.
    """.trimIndent()
}

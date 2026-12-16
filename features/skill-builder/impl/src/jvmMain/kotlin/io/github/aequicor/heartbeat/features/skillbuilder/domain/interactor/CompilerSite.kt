package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource.Trial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Artifacts
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.compilerDiagnostic
import java.net.URI
import java.net.URISyntaxException

private val Location = Regex("""^(?:e:\s+)?(?:\./)?(.+?\.(?:java|kt|tsx?|jsx?))(?::\s*\(?|\()(\d+)\b""")
private val MissingParameter = Regex("""No value passed for parameter '([\w]+)'""")
private val DirectCall = Regex("""^([A-Za-z_]\w*)\s*[({]""")
private val Hunk = Regex("""@@ -\d+,\d+ \+(\d+),\d+ @@""")
private const val MaxDeclarationLines = 24
private const val MaxRepairFiles = 3

/** A call-site error may refer to an untouched test. Never grant write access to that caller. */
internal data class CompilerSite(val path: String, val line: Int, val diagnostic: String, val target: String) {

    val missingParameter: String? get() = MissingParameter.find(diagnostic)?.groupValues?.get(1)

    companion object {
        fun find(
            snapshot: ExecutionSnapshot,
            artifacts: Artifacts,
            checks: List<VerificationOutcome>,
            root: String? = null,
            workerDiagnostic: String? = null,
        ): List<CompilerSite> {
            val enabled = snapshot.repairCompilation && snapshot.usesDirectPrompt && !artifacts.incomplete
            val failed = checks.singleOrNull { it.label == VerificationOutcome.Automatic && !it.control }
                ?.takeIf { it.passed == false && it.attempt == 1 }
            val target = failed?.target?.takeIf { it in snapshot.availableChecks.orEmpty() }
            if (!enabled || target == null) return listOf()
            val diagnostics = failed.detail.lineSequence().mapNotNull { it.compilerDiagnostic() }
                .filter { Location.containsMatchIn(it) }.toList()
            // Tool output can supply a location only when the frozen build failed without reporting one.
            val errors = diagnostics.ifEmpty {
                listOfNotNull(workerDiagnostic?.takeIf { failed.includesBuild() }?.compilerDiagnostic())
            }
            return errors.mapNotNull { it.siteIn(root, artifacts, target) }.distinct()
        }
    }
}

private fun String.siteIn(root: String?, artifacts: Artifacts, target: String): CompilerSite? {
    val error = replace('\\', '/')
    val location = Location.find(error)
    val raw = location?.groupValues?.get(1)
    val relative = raw?.relativeSource(root)
    val number = location?.groupValues?.get(2)?.toIntOrNull()
    if (relative == null || number == null) return null
    val diagnostic = if (raw == relative) this else error.replaceFirst(raw, "./$relative")
    val site = CompilerSite(relative, number, diagnostic, target)
    val indirect = relative !in artifacts.changedFiles && relative.endsWith(".kt") && site.missingParameter != null
    return site.takeIf { artifacts.introduced(relative, number) || indirect }
}

private val Drive = Regex("^[A-Za-z]:/")
private val EscapedSeparator = Regex("(?i)%(?:2f|5c)")

/** Compare compiler paths lexically, without opening files or guessing their location by suffix. */
private fun String.relativeSource(root: String?): String? {
    val source = if (startsWith("file:", ignoreCase = true)) localFilePath() ?: return null else this
    val prefix = root?.replace('\\', '/')?.trimEnd('/')?.plus("/")
    val windows = Drive.containsMatchIn(source)
    val relative = when {
        !windows && !source.startsWith('/') -> source.removePrefix("./")
        prefix != null && source.startsWith(prefix, ignoreCase = windows) -> source.drop(prefix.length)
        else -> null
    }
    return relative?.takeUnless { path ->
        ':' in path || path.any(Char::isISOControl) || path.split('/').any { it.isEmpty() || it == "." || it == ".." }
    }
}

private fun String.localFilePath(): String? {
    val uri = try {
        URI(replace(" ", "%20"))
    } catch (_: URISyntaxException) {
        return null
    }
    val local = uri.rawAuthority == null && uri.rawQuery == null && uri.rawFragment == null
    val path = uri.path
    return when {
        path == null || !local || EscapedSeparator.containsMatchIn(this) -> null
        Drive.containsMatchIn(path.removePrefix("/")) -> path.removePrefix("/")
        else -> path
    }
}

internal fun List<CompilerSite>.sourcePaths(original: Artifacts): Set<String> {
    val paths = map { it.path }.filter { it in original.changedFiles }.toMutableSet()
    if (any { it.missingParameter != null && it.path.endsWith(".kt") }) {
        paths.addAll(original.changedFiles.filter { it.endsWith(".kt") })
    }
    return paths
}

/** Resolve a frozen Kotlin test caller to a unique modified declaration, never by file-name guessing. */
internal suspend fun List<CompilerSite>.resolve(
    trial: Trial,
    original: Artifacts,
    sources: Map<String, String>,
): List<CompilerSite> {
    val resolved = mapNotNull { site ->
        if (original.introduced(site.path, site.line)) return@mapNotNull site
        if (site.path in original.changedFiles) return@mapNotNull null
        val param = site.missingParameter ?: return@mapNotNull null
        val column = site.diagnostic.substringAfter(":${site.line}:").substringBefore(' ').toIntOrNull()
            ?: return@mapNotNull null
        val test = trial.originalTest(site.path)?.lines()?.getOrNull(site.line - 1) ?: return@mapNotNull null
        if (column !in 1..test.length) return@mapNotNull null
        val name = DirectCall.find(test.drop(column - 1))?.groupValues?.get(1) ?: return@mapNotNull null
        val candidates = sources.flatMap { (path, source) ->
            changedSignature(path, source, name, param, original).map { line ->
                site.copy(path = path, line = line, diagnostic = "${site.diagnostic} Check the new signature of $name.")
            }
        }
        candidates.singleOrNull()
    }.distinctBy { it.path }
    return resolved.takeIf { it.size <= MaxRepairFiles }.orEmpty()
}

private fun changedSignature(
    path: String,
    source: String,
    name: String,
    parameter: String,
    original: Artifacts,
): List<Int> {
    val declaration = Regex("""\bfun\s+${Regex.escape(name)}\s*\(""")
    val argument = Regex("""\b${Regex.escape(parameter)}\s*:""")
    val lines = source.lines()
    return lines.indices.filter { declaration.containsMatchIn(lines[it]) }.mapNotNull { start ->
        val end = (start until minOf(lines.size, start + MaxDeclarationLines))
            .firstOrNull { lines[it].trimStart().startsWith(')') } ?: return@mapNotNull null
        val signature = start until end
        if (signature.none { argument.containsMatchIn(lines[it]) }) return@mapNotNull null
        signature.map { it + 1 }.firstOrNull { original.introduced(path, it) }
    }
}

private fun Artifacts.introduced(path: String, number: Int): Boolean {
    var selected = false
    var cursor = 0
    for (line in reviewDiff.lineSequence()) {
        when {
            line.startsWith("diff --git ") -> {
                selected = line == "diff --git a/$path b/$path" && path in changedFiles
                cursor = 0
            }
            selected && line.startsWith("@@ ") ->
                cursor = Hunk.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            cursor <= 0 -> continue
            line.startsWith('+') -> if (cursor++ == number) return true
            line.startsWith(' ') -> cursor++
        }
    }
    return false
}

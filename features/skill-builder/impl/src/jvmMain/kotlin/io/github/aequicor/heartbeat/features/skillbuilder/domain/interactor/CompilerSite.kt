package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource.Trial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Artifacts
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.compilerDiagnostic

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
        ): List<CompilerSite> {
            if (!snapshot.repairCompilation || !snapshot.usesOriginalPrompt || artifacts.incomplete) return emptyList()
            val failed = checks.singleOrNull { it.label == VerificationOutcome.Automatic && !it.control }
                ?.takeIf { it.passed == false && it.attempt == 1 } ?: return emptyList()
            val target = failed.target?.takeIf { it in snapshot.availableChecks.orEmpty() } ?: return emptyList()
            return failed.detail.lineSequence().mapNotNull { it.compilerDiagnostic() }.mapNotNull { error ->
                val location = Location.find(error.replace('\\', '/')) ?: return@mapNotNull null
                val path = location.groupValues[1]
                val number = location.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                val site = CompilerSite(path, number, error, target)
                val indirect = path !in artifacts.changedFiles && path.endsWith(".kt") && site.missingParameter != null
                site.takeIf { artifacts.introduced(path, number) || indirect }
            }.distinct().toList()
        }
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
    if (path !in changedFiles) return false
    var selected = false
    var cursor = 0
    for (line in reviewDiff.lineSequence()) {
        when {
            line.startsWith("diff --git ") -> {
                selected = line == "diff --git a/$path b/$path"
                cursor = 0
            }
            !selected -> continue
            line.startsWith("@@ ") -> cursor = Hunk.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            cursor <= 0 -> continue
            line.startsWith('+') -> if (cursor++ == number) return true
            line.startsWith(' ') -> cursor++
        }
    }
    return false
}

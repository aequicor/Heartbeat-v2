package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog.Option
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck

/** Match observed edits to the deepest project module. Neither agent messages nor tool titles select commands. */
internal class AutomaticCheck(private val available: List<String>) {

    fun select(options: List<Option>, artifacts: ExecutionResult.Artifacts): Option? {
        val eligible = eligible(options, artifacts)
        val applicable = artifacts.changedFiles.sorted().mapNotNull { file ->
            eligible.filter { it.scope.isEmpty() || file.startsWith(it.scope + "/") }.maxByOrNull { it.scope.length }
        }
        return applicable.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    /** A recorded check covers only its own module. Use the same deepest-scope rule on replay. */
    fun covers(target: String, artifacts: ExecutionResult.Artifacts): Boolean {
        val selected = target.moduleScope()
        val scopes = available.map { it.moduleScope() }.toSet() + selected
        return artifacts.changedFiles.all { path ->
            scopes.filter { it.isEmpty() || path.startsWith("$it/") }.maxByOrNull { it.length } == selected
        }
    }

    // ProjectCheckCatalog stores IDs as runner[:module...]:task. IDs never become commands.
    private fun String.moduleScope(): String = substringAfter(':').substringBeforeLast(':', "").replace(':', '/')

    /** A UI counterexample may exercise a different module than the implementation change. */
    fun fixtures(
        options: List<Option>,
        artifacts: ExecutionResult.Artifacts,
        checks: List<TaskCheck>,
    ): Map<Option, List<TaskCheck>> {
        val targets = eligible(options, artifacts).filter {
            it.id.startsWith("gradle:") && (it.id.endsWith(":jvmTest") || it.id.endsWith(":test"))
        }
        return checks.filter { it.fixture.isNotBlank() }.mapNotNull { check ->
            val target = targets.singleOrNull {
                val prefix = if (it.scope.isEmpty()) "src/" else "${it.scope}/src/"
                check.path.startsWith(prefix)
            }
            target?.let { it to check }
        }.groupBy({ it.first }, { it.second })
    }

    private fun eligible(options: List<Option>, artifacts: ExecutionResult.Artifacts): List<Option> {
        if (artifacts.incomplete || artifacts.changedFiles.any(::changesBuild)) return listOf()
        return options.filter { it.id in available }
    }

    private fun changesBuild(file: String): Boolean {
        val name = file.substringAfterLast('/')
        val gradle = name.endsWith(".gradle") || name.endsWith(".gradle.kts")
        return name in BuildFiles || gradle || file.split('/').any { it in BuildDirectories }
    }

    private companion object {
        val BuildDirectories = setOf("gradle", "buildSrc", "build-logic", ".yarn")

        val BuildFiles = setOf(
            "gradlew", "gradlew.bat", "gradle.properties", "package.json", "package-lock.json",
            "yarn.lock", "pnpm-lock.yaml", ".yarnrc.yml", ".npmrc", ".pnpmfile.cjs", "pnpm-workspace.yaml",
        )
    }
}

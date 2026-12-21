package io.github.aequicor.heartbeat.features.acp.data

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

private const val CompilerStrategy = "ORG_GRADLE_PROJECT_kotlin.compiler.execution.strategy"
private val ManagedHome = Regex("""Heartbeat-Gradle-[a-f0-9]{24,32}""")
private val ExplicitLocations = setOf("TEMP", "TMP", "GRADLE_USER_HOME", "GRADLE_RO_DEP_CACHE")

/**
 * Kotlin/Wasm calls Path.toRealPath on each klib. Windows can allow opening a file while denying
 * enumeration of a parent in the user's profile. Use the private cache provisioned for this user
 * by tools/skill-builder/Prepare-CodexGradle.ps1, without changing profile permissions.
 */
internal fun configureCodexGradle(env: MutableMap<String, String>, pinned: Set<String>, user: Path) {
    // Avoid waiting for a separate Kotlin daemon in a restricted Windows session.
    env.putIfAbsent(CompilerStrategy, "in-process")
    val original = user.resolve(".gradle")
    val custom = ExplicitLocations.any { it in pinned } || "GRADLE_USER_HOME" in env || "GRADLE_RO_DEP_CACHE" in env
    val root = if (custom) null else privateCache(env)
    if (root == null) {
        env.putIfAbsent("GRADLE_USER_HOME", original.toString())
    } else {
        // A daemon from a different workspace retains its original Windows sandbox token.
        val options = env["GRADLE_OPTS"].orEmpty()
        if ("GRADLE_OPTS" !in pinned && "org.gradle.daemon=" !in options) {
            env["GRADLE_OPTS"] = (options + " -Dorg.gradle.daemon=false").trim()
        }
        env["GRADLE_USER_HOME"] = root.resolve("gradle").toString()
        if (Files.isDirectory(original.resolve("caches/modules-2"))) {
            env["GRADLE_RO_DEP_CACHE"] = original.resolve("caches").toString()
        }
        // Codex provisions its writable temporary directory for the child sandbox.
        env["TEMP"] = root.toString()
        env["TMP"] = root.toString()
    }
}

private fun privateCache(env: Map<String, String>): Path? {
    val local = absoluteDirectory(env["LOCALAPPDATA"])
    val common = absoluteDirectory(env["ProgramData"])
    if (local == null || common == null) return null
    return try {
        val marker = local.resolve("Heartbeat/codex-gradle.txt")
        if (Files.isRegularFile(marker, NOFOLLOW_LINKS)) {
            val name = Files.newBufferedReader(marker).use { it.readLine()?.trim() }
            name?.takeIf(ManagedHome::matches)?.let(common::resolve)?.takeIf { root ->
                root.isPrivateCache(marker)
            }
        } else null
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

private fun Path.isPrivateCache(marker: Path): Boolean {
    val owner = Files.getOwner(marker, NOFOLLOW_LINKS)
    val home = resolve("gradle")
    return listOf(this, home).all { path ->
        Files.isDirectory(path, NOFOLLOW_LINKS) && path.toRealPath() == path && Files.getOwner(path) == owner
    } && Files.isDirectory(home.resolve("caches/modules-2"), NOFOLLOW_LINKS)
}

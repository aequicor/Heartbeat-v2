package io.github.aequicor.heartbeat.features.acp.data

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class CodexGradleCacheTest {

    @Test
    fun preparedHomeKeepsTheUsersCacheReadOnlyAndChangesOnlyCodex() = fixture { root, original ->
        val env = original.toMutableMap()
        prepareWindowsAcpEnvironment("codex-acp", env, mapOf())
        val managed = root.resolve("common/$CacheName")
        assertEquals(managed.resolve("gradle").toString(), env["GRADLE_USER_HOME"])
        assertEquals(root.resolve(".gradle/caches").toString(), env["GRADLE_RO_DEP_CACHE"])
        assertEquals(managed.toString(), env["TEMP"])
        assertEquals(managed.toString(), env["TMP"])
        assertEquals("-Dorg.gradle.daemon=false", env["GRADLE_OPTS"])
        assertEquals("in-process", env[Strategy])
        val other = original.toMutableMap()
        prepareWindowsAcpEnvironment("dsh", other, mapOf())
        assertEquals(original, other)
    }

    @Test
    fun explicitPathsAndCompilerSettingsTakePrecedence() = fixture { _, original ->
        for (key in listOf("GRADLE_USER_HOME", "GRADLE_RO_DEP_CACHE", "tmp", "TEMP")) {
            val env = original.toMutableMap()
            prepareWindowsAcpEnvironment("codex-acp", env, mapOf(key to "configured", Strategy to "daemon"))
            assertEquals("configured", env.entries.single { it.key.equals(key, ignoreCase = true) }.value)
            assertEquals("daemon", env[Strategy])
            assertFalse(env.values.any { CacheName in it })
        }
    }

    @Test
    fun anInvalidOrStaleMarkerCannotRedirectBuilds() = fixture { root, original ->
        val marker = root.resolve("local/Heartbeat/codex-gradle.txt")
        for (value in listOf("../$CacheName", root.toString(), CacheName + "0", "")) {
            Files.writeString(marker, value)
            val env = original.toMutableMap()
            prepareWindowsAcpEnvironment("codex-acp", env, mapOf())
            assertEquals(root.resolve(".gradle").toString(), env["GRADLE_USER_HOME"])
            assertFalse("GRADLE_RO_DEP_CACHE" in env)
            assertFalse("TMP" in env)
        }
    }

    private fun fixture(block: (Path, Map<String, String>) -> Unit) {
        val root = Files.createTempDirectory("gradle cache ").toRealPath()
        try {
            val local = Files.createDirectories(root.resolve("local/Heartbeat"))
            Files.writeString(local.resolve("codex-gradle.txt"), CacheName)
            Files.createDirectories(root.resolve("common/$CacheName/gradle/caches/modules-2"))
            Files.createDirectories(root.resolve(".gradle/caches/modules-2"))
            block(root, mapOf(
                "USERPROFILE" to root.toString(),
                "LOCALAPPDATA" to local.parent.toString(),
                "ProgramData" to root.resolve("common").toString(),
            ))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private companion object {
        const val CacheName = "Heartbeat-Gradle-1234567890abcdef1234567890abcdef"
        const val Strategy = "ORG_GRADLE_PROJECT_kotlin.compiler.execution.strategy"
    }
}

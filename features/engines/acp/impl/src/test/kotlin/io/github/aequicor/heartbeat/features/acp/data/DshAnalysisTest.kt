package io.github.aequicor.heartbeat.features.acp.data

import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DshAnalysisTest {

    @Test
    fun lastOverlayKeepsTheAcpProfileEnvironmentAndExistingOverrides() = withDirectory { directory ->
        val userPatch = directory.resolve("user patch.yml")
        val original = "- id: tool-pwsh\n  disabled: false\n"
        Files.writeString(userPatch, original)
        val command = listOf("C:/Program Files/DSH/dsh.cmd", "--profile", "acp", "--patch", userPatch.toString())
        val launch = AcpProviderFactory.Launch(command, mapOf("LANG" to "ru"))
        val isolated = launch.forDshAnalysis(directory)
        assertEquals(command, launch.command)
        assertEquals(command + "--patch", isolated.command.dropLast(1))
        assertEquals(launch.environment, isolated.environment)
        val patch = Path.of(isolated.command.last())
        assertTrue(patch.isAbsolute)
        assertEquals(directory, patch.parent)
        assertNotEquals(userPatch, patch)
        assertEquals(original, Files.readString(userPatch))
        val rows = Files.readAllLines(patch).chunked(2)
        assertTrue(rows.all { it.first().startsWith("- id: ") && it.last() == "  disabled: true" })
        val disabled = rows.map { it.first().removePrefix("- id: ") }.toSet()
        assertTrue(disabled.containsAll(listOf(
            "tool-bash", "tool-pwsh", "tool-jobs", "optional-persistent-terminals", "optional-tool-terminal",
            "terminal-bash", "terminal-pwsh", "persistent-bash", "persistent-pwsh", "tool-exec-host",
            "tool-subagent", "tool-subagent-control", "tool-subagent-fork", "tool-agent-team",
            "subagent-spawn-in-process", "subagent-fork-in-process", "mcp-resources", "tool-fs",
            "tool-fs-search", "tool-skill", "tool-web", "tool-workflow", "tool-registry-ptc",
        )))
        assertFalse(disabled.any { it in setOf("acp", "agent-loop", "tools", "tool-registry-native", "llm") })
    }

    @Test
    fun insertsBeforeForwardedArgumentsAndDoesNotReuseAFileBetweenLaunches() = withDirectory { directory ->
        val launch = AcpProviderFactory.Launch(listOf("dsh", "acp", "--", "app argument"), mapOf())
        val first = launch.forDshAnalysis(directory)
        assertEquals(listOf("dsh", "acp", "--patch"), first.command.take(3))
        assertEquals(listOf("--", "app argument"), first.command.takeLast(2))
        val second = launch.forDshAnalysis(directory)
        assertNotEquals(first.command[3], second.command[3])
        assertEquals(Files.readString(Path.of(first.command[3])), Files.readString(Path.of(second.command[3])))
    }

    @Test
    fun acceptsJoinedLauncherOptions() = withDirectory { directory ->
        val command = listOf("dsh", "--patch=existing.yml", "--profile=acp")
        val result = AcpProviderFactory.Launch(command, mapOf()).forDshAnalysis(directory)
        assertEquals(command + "--patch", result.command.dropLast(1))
    }

    @Test
    fun rejectsUnrecognisedProfilesBeforeCreatingFiles() = withDirectory { directory ->
        for (args in listOf(
            listOf("web"), listOf("--profile", "web"), listOf("--profile"),
            listOf("--profile", "acp", "--patch"), listOf("--", "--profile", "acp"),
        )) {
            assertFailsWith<IllegalArgumentException> {
                AcpProviderFactory.Launch(listOf("dsh") + args, mapOf()).forDshAnalysis(directory)
            }
        }
        assertTrue(Files.list(directory).use { it.findAny().isEmpty })
    }

    private fun withDirectory(test: (Path) -> Unit) {
        val directory = Files.createTempDirectory("dsh analysis test ").toRealPath()
        try {
            test(directory)
        } finally {
            Files.list(directory).use { files -> files.forEach(Files::delete) }
            Files.delete(directory)
        }
    }
}

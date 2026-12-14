package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking

class WorkspaceDataSourceImplTest {

    @Test
    fun journalStaysOutsideProjectWhenSystemTempIsInsideIt() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("AGENTS.md"), "Правила проекта")
            val workspace = workspace(project.resolve("tmp"))

            val folder = workspace.temporary(project.toString())
            try {
                assertFalse(Path.of(folder).startsWith(project.toRealPath()))
                workspace.prepare(folder, project.toString(), workspace.fingerprint(project.toString()))
            } finally {
                workspace.clean(folder)
            }
        }
    }

    @Test
    fun unboundTemporaryFolderKeepsTheConfiguredRoot() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val temporary = Files.createDirectories(parent.resolve("tmp"))
            val workspace = workspace(temporary)

            val folder = workspace.temporary()
            try {
                assertTrue(Path.of(folder).startsWith(temporary.toRealPath()))
            } finally {
                workspace.clean(folder)
            }
        }
    }

    @Test
    fun generatedOutDirectoryDoesNotEnterTheRecoverySnapshot() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("AGENTS.md"), "Правила проекта")
            val output = Files.createDirectories(project.resolve("out/cache"))
            val generated = output.resolve("bundle.bin")
            Files.write(generated, ByteArray(17 * 1024 * 1024))
            Files.createDirectories(project.resolve(".heartbeat/pub"))
            Files.writeString(project.resolve(".heartbeat/pub/skill-builder.json"),
                """{"snapshotExcludes":["out"]}""")
            val temporary = Files.createDirectories(parent.resolve("tmp"))
            val workspace = workspace(temporary)

            val before = workspace.fingerprint(project.toString())
            val folder = workspace.temporary(project.toString())
            try {
                workspace.prepare(folder, project.toString(), before)
            } finally {
                workspace.clean(folder)
            }
            Files.writeString(project.resolve("out/cache/later.txt"), "later")
            val indexed = workspace.project(project.toString(), index = true)

            assertEquals(before, workspace.fingerprint(project.toString()))
            assertTrue(indexed.files.none { it.startsWith("out/") })
        }
    }

    @Test
    fun generatedOutIsIncludedWithoutProjectSettings() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.createDirectories(project.resolve("out/cache"))
            Files.writeString(project.resolve("out/cache/result.txt"), "generated")
            val workspace = workspace(parent.resolve("tmp"))

            val files = workspace.project(project.toString(), index = true).files

            assertTrue("out/cache/result.txt" in files)
        }
    }

    @Test
    fun settingsSeparatePublicAndPrivateExclusions() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.createDirectories(project.resolve("design/out"))
            Files.createDirectories(project.resolve("local/cache"))
            Files.createDirectories(project.resolve("src"))
            Files.writeString(project.resolve("design/out/a.txt"), "generated")
            Files.writeString(project.resolve("local/cache/b.txt"), "local")
            Files.writeString(project.resolve("src/main.kt"), "source")
            val settingsSource = ProjectSettingsDataSourceImpl(DirectDispatcher)
            val workspace = WorkspaceDataSourceImpl(DirectDispatcher, settingsSource, parent.resolve("tmp"))
            val settings = ProjectSettings(
                listOf(
                    SnapshotExclusion("design/out", SnapshotScope.Public),
                    SnapshotExclusion("local/cache", SnapshotScope.Private),
                ),
            )

            settingsSource.saveSettings(project.toString(), settings)

            assertEquals(settings, settingsSource.settings(project.toString()))
            val public = project.resolve(".heartbeat/pub/skill-builder.json")
            val private = project.resolve(".heartbeat/private/skill-builder.json")
            assertTrue(Files.readString(public).contains("design/out"))
            assertFalse(Files.readString(public).contains("local/cache"))
            assertTrue(Files.readString(private).contains("local/cache"))
            assertTrue(Files.readString(project.resolve(".heartbeat/private/.gitignore")).contains("!.gitignore"))
            val files = workspace.project(project.toString(), index = true).files
            assertTrue("src/main.kt" in files)
            assertFalse(files.any { it.startsWith("design/out/") || it.startsWith("local/cache/") })
        }
    }

    @Test
    fun legacySettingsAreReadAsPrivateAndRemovedAfterSave() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.createDirectories(project.resolve(".heartbeat"))
            Files.writeString(project.resolve(".heartbeat/skill-builder.json"),
                """{"snapshotExcludes":["old/cache"]}""")
            val settingsSource = ProjectSettingsDataSourceImpl(DirectDispatcher)

            val loaded = settingsSource.settings(project.toString())
            settingsSource.saveSettings(project.toString(), loaded)

            assertEquals(listOf(SnapshotExclusion("old/cache", SnapshotScope.Private)), loaded.exclusions)
            assertFalse(Files.exists(project.resolve(".heartbeat/skill-builder.json")))
            assertFalse(Files.exists(project.resolve(".heartbeat/pub/skill-builder.json")))
            assertTrue(Files.readString(project.resolve(".heartbeat/private/skill-builder.json")).contains("old/cache"))
        }
    }

    @Test
    fun privateSettingsCreateGitIgnoreWithoutSaving() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            val private = Files.createDirectories(project.resolve(".heartbeat/private"))
            Files.writeString(private.resolve("skill-builder.json"), """{"snapshotExcludes":["local/cache"]}""")
            val settingsSource = ProjectSettingsDataSourceImpl(DirectDispatcher)

            val loaded = settingsSource.settings(project.toString())

            assertEquals(listOf(SnapshotExclusion("local/cache", SnapshotScope.Private)), loaded.exclusions)
            assertTrue(Files.readString(private.resolve(".gitignore")).contains("!.gitignore"))
        }
    }

    @Test
    fun privateGitIgnoreIsRepairedWhenItsRulesAreMissing() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            val private = Files.createDirectories(project.resolve(".heartbeat/private"))
            Files.writeString(private.resolve("skill-builder.json"), """{"snapshotExcludes":["local/cache"]}""")
            Files.writeString(private.resolve(".gitignore"), "")
            val settingsSource = ProjectSettingsDataSourceImpl(DirectDispatcher)

            settingsSource.settings(project.toString())

            val rules = Files.readString(private.resolve(".gitignore")).lines().map(String::trim).toSet()
            assertTrue("*" in rules)
            assertTrue("!.gitignore" in rules)
        }
    }

    @Test
    fun transactionalTrialCapturesUnreportedChangesAndRestoresTheWholeTree() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("a.txt"), "A")
            Files.writeString(project.resolve("b.txt"), "B")
            Files.createDirectories(project.resolve("build"))
            Files.writeString(project.resolve("build/out.txt"), "generated")
            Files.createDirectories(project.resolve("empty"))
            val workspace = workspace(parent.resolve("tmp"))
            val before = workspace.fingerprint(project.toString())
            val folder = workspace.temporary(project.toString())
            try {
                workspace.prepare(folder, project.toString(), before, transactional = true)
                val trial = workspace.variant(folder, mapOf())
                Files.writeString(project.resolve("a.txt"), "A2")
                Files.writeString(project.resolve("c.txt"), "C")
                Files.delete(project.resolve("b.txt"))
                Files.delete(project.resolve("empty"))

                val artifacts = trial.capture()

                assertTrue("a.txt" in artifacts.changedFiles)
                assertTrue("b.txt" in artifacts.changedFiles)
                assertTrue("c.txt" in artifacts.changedFiles)
                assertFalse("build/out.txt" in artifacts.changedFiles)

                workspace.recover(folder, project.toString(), before, applied = false)

                assertEquals("A", Files.readString(project.resolve("a.txt")))
                assertEquals("B", Files.readString(project.resolve("b.txt")))
                assertFalse(Files.exists(project.resolve("c.txt")))
                assertTrue(Files.isDirectory(project.resolve("empty")))
                assertEquals("generated", Files.readString(project.resolve("build/out.txt")))
                assertEquals(before, workspace.fingerprint(project.toString()))
            } finally {
                workspace.clean(folder)
            }
        }
    }

    @Test
    fun forceRecoverUnblocksAnOlderTrialWithoutOwnership() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("a.txt"), "A")
            val workspace = workspace(parent.resolve("tmp"))
            val before = workspace.fingerprint(project.toString())
            val folder = workspace.temporary(project.toString())
            try {
                workspace.prepare(folder, project.toString(), before)
                workspace.variant(folder, mapOf())
                Files.writeString(project.resolve("a.txt"), "changed")
                Files.writeString(project.resolve("new.txt"), "new")

                workspace.forceRecover(folder, project.toString(), before)

                assertEquals("A", Files.readString(project.resolve("a.txt")))
                assertFalse(Files.exists(project.resolve("new.txt")))
                assertEquals(before, workspace.fingerprint(project.toString()))
            } finally {
                workspace.clean(folder)
            }
        }
    }

    @Test
    fun keptTrialLeavesTheCurrentTreeAsTheNextBaseline() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("a.txt"), "A")
            val workspace = workspace(parent.resolve("tmp"))
            val before = workspace.fingerprint(project.toString())
            val folder = workspace.temporary(project.toString())
            try {
                workspace.prepare(folder, project.toString(), before, transactional = true, keep = true)
                workspace.variant(folder, mapOf())
                Files.writeString(project.resolve("a.txt"), "kept")
                Files.writeString(project.resolve("b.txt"), "new")

                workspace.recover(folder, project.toString(), before, applied = false)

                assertEquals("kept", Files.readString(project.resolve("a.txt")))
                assertEquals("new", Files.readString(project.resolve("b.txt")))
            } finally {
                workspace.clean(folder)
            }
        }
    }

    @Test
    fun editsOutsideTheProjectAreIgnoredInsteadOfStoppingTheRun() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("a.txt"), "A")
            val workspace = workspace(parent.resolve("tmp"))
            val before = workspace.fingerprint(project.toString())
            val folder = workspace.temporary(project.toString())
            try {
                workspace.prepare(folder, project.toString(), before)
                val trial = workspace.variant(folder, mapOf())

                trial.edited(setOf("../outside.txt", "build/cache.bin"))

                assertEquals(before, workspace.fingerprint(project.toString()))
            } finally {
                workspace.clean(folder)
            }
        }
    }

    @Test
    fun authoringJsonIsRestoredFromMemoryWithoutACopy() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            Files.writeString(project.resolve("Main.kt"), "fun main() = Unit")
            Files.writeString(project.resolve("hypotheses.json"), "[]")
            val nested = Files.createDirectories(project.resolve("data"))
            Files.writeString(nested.resolve("criteria.json"), "{}")
            val workspace = workspace(parent.resolve("tmp"))
            val before = workspace.fingerprint(project.toString())
            val snapshot = workspace.captureJson(project.toString())

            Files.writeString(project.resolve("hypotheses.json"), "[{\"stale\":true}]")
            Files.writeString(project.resolve("new.json"), "{}")
            Files.delete(nested.resolve("criteria.json"))
            workspace.restoreJson(project.toString(), snapshot)

            assertEquals("[]", Files.readString(project.resolve("hypotheses.json")))
            assertEquals("{}", Files.readString(nested.resolve("criteria.json")))
            assertTrue(Files.notExists(project.resolve("new.json")))
            assertEquals(before, workspace.fingerprint(project.toString()))
        }
    }

    @Test
    fun duplicateExclusionStaysPrivateWhenBothFilesContainIt() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            val public = Files.createDirectories(project.resolve(".heartbeat/pub"))
            val private = Files.createDirectories(project.resolve(".heartbeat/private"))
            Files.writeString(public.resolve("skill-builder.json"),
                """{"snapshotExcludes":["cache","design/out"]}""")
            Files.writeString(private.resolve("skill-builder.json"), """{"snapshotExcludes":["cache"]}""")
            val settingsSource = ProjectSettingsDataSourceImpl(DirectDispatcher)

            val loaded = settingsSource.settings(project.toString())
            settingsSource.saveSettings(project.toString(), loaded)

            assertEquals(
                listOf(
                    SnapshotExclusion("cache", SnapshotScope.Private),
                    SnapshotExclusion("design/out", SnapshotScope.Public),
                ),
                loaded.exclusions,
            )
            assertFalse(Files.readString(public.resolve("skill-builder.json")).contains("cache"))
            assertTrue(Files.readString(public.resolve("skill-builder.json")).contains("design/out"))
            assertTrue(Files.readString(private.resolve("skill-builder.json")).contains("cache"))
        }
    }

    @Test
    fun settingsRejectProtectedAndEscapingPaths() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            val settings = Files.createDirectories(project.resolve(".heartbeat/pub")).resolve("skill-builder.json")
            val settingsSource = ProjectSettingsDataSourceImpl(DirectDispatcher)
            val forbidden = listOf(
                "AGENTS.md",
                "skills/demo",
                "../outside",
                project.resolve("cache").toString(),
            )

            forbidden.forEach { path ->
                val value = path.replace('\\', '/')
                Files.writeString(settings, """{"snapshotExcludes":["$value"]}""")
                assertFailsWith<IllegalStateException> { settingsSource.settings(project.toString()) }
            }
        }
    }

    private inline fun withDirectory(prefix: String, block: (Path) -> Unit) {
        val directory = Files.createTempDirectory(prefix)
        try {
            block(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun workspace(temporary: Path): WorkspaceDataSourceImpl =
        WorkspaceDataSourceImpl(DirectDispatcher, ProjectSettingsDataSourceImpl(DirectDispatcher), temporary)

    private object DirectDispatcher : CoroutineDispatcher() {

        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }
}

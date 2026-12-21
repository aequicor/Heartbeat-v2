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
    fun terminalChangesWithoutAcpReceiptsAreRecoveredAfterRestart() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val root = Files.createDirectory(parent.resolve("project"))
            val folder = parent.resolve("journal")
            val source = Files.writeString(root.resolve("source.kt"), "unsaved edits")
            val deleted = Files.writeString(root.resolve("delete.txt"), "original")
            val large = root.resolve("large.bin")
            val length = 17L * 1024 * 1024
            java.io.RandomAccessFile(large.toFile(), "rw").use {
                it.seek(length - 1)
                it.write(42)
            }
            val directory = root.toString()
            val worker = workspace(folder)
            val before = worker.fingerprint(directory)
            val journal = worker.temporary(directory)
            try {
                worker.prepare(journal, directory, before, transactional = true)
                worker.variant(journal, emptyMap())
                val saved = Path.of(journal, "baseline", "source.kt")
                assertFalse(Files.isSameFile(saved, source))
                val command = if (System.getProperty("os.name").startsWith("Windows")) {
                    listOf("cmd.exe", "/d", "/c", "echo edit>source.kt && del delete.txt && echo new>new.txt")
                } else listOf("sh", "-c", "echo edit > source.kt && rm delete.txt && echo new > new.txt")
                assertEquals(0, ProcessBuilder(command).directory(root.toFile()).start().waitFor())
                Files.writeString(large, "truncated")
                assertEquals("unsaved edits", Files.readString(saved))
                val restarted = workspace(folder)
                restarted.recover(journal, directory, before, applied = false)
                assertEquals("unsaved edits", Files.readString(source))
                assertEquals("original", Files.readString(deleted))
                assertFalse(Files.exists(root.resolve("new.txt")))
                assertEquals(length, Files.size(large))
                assertEquals(before, restarted.fingerprint(directory))
            } finally {
                worker.clean(journal)
            }
        }
    }

    @Test
    fun backupFiltersSecretsEvenWhenSplitAcrossBuffers() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectory(parent.resolve("project"))
            val file = project.resolve("config.txt")
            val content = "x".repeat(65530) + "password" + " ".repeat(70000) + "=sourceOnlyCredential"
            Files.writeString(file, content)
            val workspace = workspace(parent.resolve("tmp"))
            workspace.isolated(project.toString(), copyProject = true) { copy ->
                assertFalse(Files.exists(Path.of(copy, "config.txt")))
            }
            assertEquals(content, Files.readString(file))
        }
    }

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
            assertFailsWith<IllegalStateException> {
                workspace.project(project.toString(), index = false, reviewed = setOf("out/cache/later.txt"))
            }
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
    fun directoryPatternsApplyToNewFoldersInIndexesSnapshotsAndReviews() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectory(parent.resolve("project"))
            val root = project.toString()
            val source = ProjectSettingsDataSourceImpl(DirectDispatcher)
            val workspace = WorkspaceDataSourceImpl(DirectDispatcher, source, parent.resolve("tmp"))
            val settings = ProjectSettings(
                listOf(
                    SnapshotExclusion("**/cache", SnapshotScope.Private),
                    SnapshotExclusion("*/out", SnapshotScope.Public),
                ),
            )
            source.saveSettings(root, settings)
            assertEquals(settings, source.settings(root))
            Files.createDirectories(project.resolve("a/b/out"))
            Files.writeString(project.resolve("a/b/out/source.kt"), "keep")
            Files.writeString(project.resolve("a/cache"), "same name, ordinary file")
            val before = workspace.fingerprint(root)
            val ignored = listOf("cache", "a/out", "a/b/cache")
            for (path in ignored) Files.writeString(Files.createDirectory(project.resolve(path)).resolve("x"), "skip")
            assertEquals(before, workspace.fingerprint(root))
            val files = workspace.project(root, index = true).files
            assertTrue("a/b/out/source.kt" in files)
            assertTrue("a/cache" in files)
            assertTrue(ignored.none { "$it/x" in files })
            assertFailsWith<IllegalStateException> {
                workspace.project(root, index = false, reviewed = setOf("a/b/cache/x"))
            }
            val saved = source.extendExclusions(root, listOf("a/out", "a/b/cache", "*/out"))
            assertEquals(settings, saved)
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
    fun retryingASavedAssessmentDoesNotRevertUnrelatedEdits() = runBlocking {
        withDirectory("heartbeat-assessment-") { parent ->
            val project = Files.createDirectories(parent.resolve("project"))
            val file = Files.writeString(project.resolve("a.txt"), "before")
            val source = workspace(parent.resolve("tmp"))
            val fingerprint = source.fingerprint(project.toString())
            val folder = source.temporary(project.toString())
            try {
                source.prepare(folder, project.toString(), fingerprint, transactional = true)
                Files.writeString(file, "changed after recovery")
                assertFailsWith<IllegalStateException> {
                    source.recover(folder, project.toString(), fingerprint, applied = false)
                }
                assertEquals("changed after recovery", Files.readString(file))
            } finally {
                source.clean(folder)
            }
        }
    }

    @Test
    fun nestedFilesAreReviewedAppliedAndRestoredWithTheirDirectories() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val project = Files.createDirectory(parent.resolve("project"))
            val root = project.toString()
            val guide = ".agents/skills/compose-code-review/SKILL.md"
            val helper = ".agents/skills/compose-code-review/scripts/check.sh"
            val existing = "review/settings.json"
            Files.createDirectory(project.resolve("review"))
            Files.writeString(project.resolve(existing), "{}")
            val changes = mapOf(guide to "Guide", helper to "echo check", existing to "[]")
            val workspace = workspace(parent.resolve("tmp"))
            val original = workspace.project(root, index = false, reviewed = changes.keys).before
            assertEquals(mapOf(guide to null, helper to null, existing to "{}"), original)
            val before = workspace.fingerprint(root)
            val folder = workspace.temporary(root)
            try {
                workspace.prepare(folder, root, before, transactional = true)
                val trial = workspace.variant(folder, changes)
                changes.forEach { (path, text) -> assertEquals(text, Files.readString(project.resolve(path))) }
                assertEquals(original, trial.capture().configurationBefore)
                workspace.recover(folder, root, before, applied = false)
                assertFalse(Files.exists(project.resolve(".agents")))
                assertEquals("{}", Files.readString(project.resolve(existing)))
                assertEquals(before, workspace.fingerprint(root))
            } finally {
                workspace.clean(folder)
            }

            val application = workspace.temporary(root)
            try {
                workspace.exclusive(application, root, before, "apply") {
                    workspace.apply(application, root, before, changes, original)
                    workspace.recover(application, root, before, applied = true)
                }
                changes.forEach { (path, text) -> assertEquals(text, Files.readString(project.resolve(path))) }
            } finally {
                workspace.clean(application)
            }
        }
    }

    @Test
    fun unsafeConfigurationPathsAreRejectedBeforeWriting() = runBlocking {
        withDirectory("heartbeat-workspace-") { parent ->
            val workspace = workspace(parent.resolve("tmp"))
            for (path in listOf("../outside", "/root", "C:/root", "a/../b", ".git/config", ".heartbeat/private/x",
                "a/.env", "a/file:stream", "a/CON.txt", "a//b", "a/./b", "a/.. /b", "a\\..\\b")) {
                assertFailsWith<IllegalStateException>(path) { workspace.validate(mapOf(path to "bad")) }
            }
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
                ".heartbeat",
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
        // Production uses the canonical project path. On macOS java.io.tmpdir starts with the /var symlink.
        val directory = Files.createTempDirectory(prefix).toRealPath()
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

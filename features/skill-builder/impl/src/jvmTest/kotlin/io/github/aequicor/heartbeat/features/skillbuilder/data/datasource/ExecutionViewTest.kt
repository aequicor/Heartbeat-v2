package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.data.view.ExecutionView
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.UnionView
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class ExecutionViewTest {

    @Test
    fun snapshotCopyIsRetiredBeforeCleanupAndNeverReusedByTheNextTrial() = runBlocking {
        val temp = Files.createTempDirectory("heartbeat-copy-retirement").toRealPath()
        try {
            if (temp.fileSystem.separator == "\\") return@runBlocking
            val jobs = ArrayDeque<Runnable>()
            val workspace = WorkspaceDataSourceImpl(
                Dispatchers.IO, ProjectSettingsDataSourceImpl(Dispatchers.IO), temp,
                cleanupExecutor = { jobs.add(it) }, openView = { _, _, _ -> null },
            )
            val root = Files.createDirectory(temp.resolve("source"))
            val original = Files.writeString(root.resolve("file"), "source")
            val path = root.toString()
            val key = workspace.executionFingerprint(path)
            val folder = workspace.temporary(path)
            workspace.prepare(folder, path, key)
            val first = workspace.variant(folder, emptyMap())
            assertTrue(first.capture().changedFiles.isEmpty())
            workspace.recover(folder, path, key, false)
            assertFalse(Files.exists(Path.of(first.directory)))
            val next = workspace.variant(folder, emptyMap())
            val file = Files.writeString(Path.of(next.directory, "file"), "edit")
            workspace.recover(folder, path, key, false)
            assertFalse(Files.exists(file))
            workspace.clean(folder)
            assertEquals(2, jobs.size)
            jobs.removeLast().run()
            assertTrue(Files.exists(Path.of(folder)))
            jobs.removeFirst().run()
            assertFalse(Files.exists(Path.of(folder)))
            assertEquals("source", Files.readString(original))
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun disposableTrialKeepsDirtyFilesIntactEvenDuringTerminalWrites() = runBlocking {
        val temp = Files.createTempDirectory("heartbeat-view").toRealPath()
        val settings = ProjectSettingsDataSourceImpl(Dispatchers.IO)
        val workspace = WorkspaceDataSourceImpl(Dispatchers.IO, settings, temp, cleanupExecutor = { it.run() })
        try {
            val root = Files.createDirectory(temp.resolve("source"))
            val source = Files.writeString(root.resolve("file.kt"), "uncommitted")
            val deep = Path.of("src/" + "long-module-name/".repeat(17) + "исходники")
            Files.writeString(Files.createDirectories(root.resolve(deep)).resolve("Review.kt"), "read only")
            val deleted = Files.writeString(root.resolve("old.kt"), "before")
            val rules = Files.writeString(root.resolve("AGENTS.md"), "original")
            val excluded = Files.createDirectory(root.resolve("build"))
            Files.writeString(excluded.resolve("cache"), "ignored")
            val key = workspace.executionFingerprint(root.toString())
            val folder = workspace.temporary(root.toString())
            workspace.prepare(folder, root.toString(), key)
            val trial = workspace.variant(folder, mapOf("AGENTS.md" to "hypothesis"))
            val view = Path.of(trial.directory)
            assertFalse(view.startsWith(root))
            assertFalse(Files.isSameFile(source, view.resolve("file.kt")))
            if (view.fileName.toString() == "copy") assertFalse(Files.exists(view.resolve("build/cache")))
            assertEquals("hypothesis", Files.readString(view.resolve("AGENTS.md")))
            val command = if (System.getProperty("os.name").startsWith("Windows")) {
                listOf("cmd.exe", "/d", "/c", "echo edit>file.kt && del old.kt && echo new>new.kt")
            } else listOf("sh", "-c", "echo edit > file.kt && rm old.kt && echo new > new.kt")
            assertEquals(0, ProcessBuilder(command).directory(view.toFile()).start().waitFor())
            assertEquals("uncommitted", Files.readString(source))
            assertEquals("before", Files.readString(deleted))
            assertEquals("original", Files.readString(rules))
            assertFalse(Files.exists(root.resolve("new.kt")))
            val report = trial.capture()
            assertEquals(setOf("file.kt", "old.kt", "new.kt"), report.changedFiles.toSet())
            assertEquals("original", report.configurationBefore["AGENTS.md"])
            workspace.recover(folder, root.toString(), key, false)
            assertFalse(Files.exists(view))
            val next = workspace.variant(folder, emptyMap())
            if (view.fileSystem.separator == "\\") {
                // Reproduce ERROR_ALREADY_EXISTS: the provider writes before the first external listing.
                // Identical contents must still yield an empty diff, and the local file must survive.
                val local = Files.writeString(Path.of(next.directory, "AGENTS.md"), "original")
                val client = ProcessBuilder("cmd.exe", "/d", "/c", "dir /s /b")
                    .directory(Path.of(next.directory).toFile()).redirectErrorStream(true).start()
                val listing = client.inputStream.bufferedReader().use { it.readText() }
                assertEquals(0, client.waitFor(), listing)
                assertTrue("Review.kt" in listing)
                assertEquals("original", Files.readString(local))
            }
            assertEquals("uncommitted", Files.readString(Path.of(next.directory, "file.kt")))
            val nested = Path.of(next.directory).resolve(deep)
            assertTrue(nested.toString().length > 260)
            assertEquals("read only", Files.readString(nested.resolve("Review.kt")))
            assertTrue(next.capture().changedFiles.isEmpty())
            Files.writeString(source, "external edit")
            val cleanup = ArrayDeque<Runnable>()
            val restarted = WorkspaceDataSourceImpl(
                Dispatchers.IO, settings, temp, cleanupExecutor = { cleanup.add(it) },
            )
            restarted.forceRecover(folder, root.toString(), key)
            restarted.clean(folder)
            if (view.fileSystem.separator == "\\") {
                assertTrue(Files.exists(Path.of(folder)))
                cleanup.single().run()
            }
            assertEquals("external edit", Files.readString(source))
            assertFalse(Files.exists(Path.of(folder)))
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun trialKeepsGitAndTerminalWritesInsideTheView() = runBlocking {
        val temp = Files.createTempDirectory("heartbeat-git-view").toRealPath()
        val workspace = WorkspaceDataSourceImpl(Dispatchers.IO, ProjectSettingsDataSourceImpl(Dispatchers.IO), temp)
        fun git(dir: Path, vararg args: String): String {
            val process = ProcessBuilder(listOf("git", "-C", dir.toString()) + args)
                .redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText().trim() }
            assertEquals(0, process.waitFor(), text)
            return text
        }
        try {
            val source = Files.createDirectory(temp.resolve("original"))
            val file = Files.writeString(source.resolve("file.txt"), "staged")
            git(source, "init", "-q")
            git(source, "add", "file.txt")
            Files.writeString(file, "user edits")
            val root = source.toString()
            val key = workspace.executionFingerprint(root)
            val folder = workspace.temporary(root)
            val log = mutableListOf<String>()
            try {
                workspace.prepare(folder, root, key)
                val trial = workspace.variant(folder, mapOf("AGENTS.md" to "review"), log::add)
                val view = Path.of(trial.directory)
                if (System.getProperty("os.name").startsWith("Windows")) {
                    assertEquals("Виртуальная папка · CfAPI", log.single())
                } else assertTrue("unionfs" in log.single())
                assertEquals("user edits", Files.readString(view.resolve("file.txt")))
                assertEquals("staged", git(view, "show", ":file.txt"))
                Files.writeString(view.resolve("file.txt"), "agent edits")
                git(view, "add", "file.txt")
                assertEquals("agent edits", git(view, "show", ":file.txt"))
                assertEquals("staged", git(source, "show", ":file.txt"))
                assertEquals("user edits", Files.readString(file))
                assertFalse(Files.exists(source.resolve("AGENTS.md")))
                assertEquals(listOf("file.txt"), trial.capture().changedFiles)
                workspace.recover(folder, root, key, false)
            } finally {
                workspace.clean(folder)
            }
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun indexedViewVisitsOnlyReportedFilesAndNeverRevertsTheSource() = runBlocking {
        val temp = Files.createTempDirectory("heartbeat-view").toRealPath()
        try {
            val root = Files.createDirectory(temp.resolve("source"))
            val source = Files.writeString(root.resolve("logic.kt"), "before")
            Files.writeString(root.resolve("unrelated.kt"), "must not appear as deleted")
            val settings = Files.createDirectories(root.resolve(".heartbeat/pub"))
            Files.writeString(settings.resolve("skill-builder.json"), """{"snapshotExcludes":["*/out"]}""")
            val output = Files.createDirectories(root.resolve("app/out"))
            Files.writeString(output.resolve("ignore.kt"), "generated")
            if (root.fileSystem.separator == "/") {
                // A full fingerprint or backup would reject this unrelated link.
                Files.createSymbolicLink(root.resolve("unused"), root.resolve("absent"))
            }
            var closed = false
            var scans = 0
            val workspace = WorkspaceDataSourceImpl(
                Dispatchers.IO, ProjectSettingsDataSourceImpl(Dispatchers.IO), temp,
            ) { _, owner, excluded ->
                assertEquals(setOf("*/out"), excluded) // the project's own exclusions reach the trial folder
                object : ExecutionView {
                    override val directory = Files.createDirectory(owner.resolve("upper"))
                    override fun changes(includeDirectory: (Path) -> Boolean): Set<Path> {
                        scans++
                        assertTrue(includeDirectory(Path.of("")))
                        assertTrue(includeDirectory(Path.of("app/src")))
                        assertFalse(includeDirectory(Path.of(".git/objects")))
                        assertFalse(includeDirectory(Path.of("app/build")))
                        assertFalse(includeDirectory(Path.of("app/out")))
                        return setOf(
                            Path.of("logic.kt"), Path.of("build/generated.kt"),
                            Path.of("app"), Path.of("app/out/ignore.kt"),
                        )
                    }

                    override fun close() { closed = true }
                }
            }
            val path = root.toString()
            val key = workspace.executionFingerprint(path)
            val folder = workspace.temporary(path)
            workspace.prepare(folder, path, key)
            assertFalse(Files.exists(Path.of(folder, "baseline")))
            val trial = workspace.variant(folder, emptyMap())
            Files.writeString(Path.of(trial.directory, "logic.kt"), "after")
            trial.edited(setOf("logic.kt"))
            assertEquals(listOf("logic.kt"), trial.preview(refresh = false)?.changedFiles)
            assertEquals(0, scans)
            trial.preview()
            assertEquals(1, scans)
            assertEquals(listOf("logic.kt"), trial.captureAll().changedFiles)
            assertEquals(2, scans)
            assertEquals("before", Files.readString(source))
            workspace.recover(folder, trial.sourceDirectory, key, false, intermediate = true)
            assertTrue(closed)
            workspace.clean(folder)
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun applyingReviewedSettingsDetectsNewLocalEdits() = runBlocking {
        val temp = Files.createTempDirectory("heartbeat-view-apply").toRealPath()
        val workspace = WorkspaceDataSourceImpl(Dispatchers.IO, ProjectSettingsDataSourceImpl(Dispatchers.IO), temp)
        try {
            val source = Files.createDirectory(temp.resolve("source"))
            val rules = Files.writeString(source.resolve("AGENTS.md"), "before")
            val root = source.toString()
            val key = workspace.executionFingerprint(root)
            val files = mapOf("AGENTS.md" to "after")
            suspend fun apply() {
                val folder = workspace.temporary(root)
                try {
                    workspace.exclusive(folder, root, key, "apply") {
                        var applied = false
                        try {
                            workspace.apply(folder, root, key, files, mapOf("AGENTS.md" to "before"))
                            applied = true
                        } finally {
                            workspace.recover(folder, root, key, applied)
                        }
                    }
                } finally {
                    workspace.clean(folder)
                }
            }
            Files.writeString(rules, "user edits")
            kotlin.test.assertFailsWith<IllegalStateException> { apply() }
            assertEquals("user edits", Files.readString(rules))
            Files.writeString(rules, "before")
            apply()
            assertEquals("after", Files.readString(rules))
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun unionIndexMapsTombstonesAndNewFilesWithoutListingTheSource() {
        val upper = Files.createTempDirectory("heartbeat-upper")
        try {
            Files.createDirectories(upper.resolve(".unionfs/src/old_HIDDEN~"))
            Files.createFile(upper.resolve(".unionfs/src/removed.kt_HIDDEN~"))
            Files.createDirectory(upper.resolve("src"))
            Files.createFile(upper.resolve("src/added.kt"))
            assertEquals(
                setOf(Path.of("src/old"), Path.of("src/removed.kt"), Path.of("src/added.kt")),
                UnionView.changedPaths(upper),
            )
        } finally {
            upper.toFile().deleteRecursively()
        }
    }
}

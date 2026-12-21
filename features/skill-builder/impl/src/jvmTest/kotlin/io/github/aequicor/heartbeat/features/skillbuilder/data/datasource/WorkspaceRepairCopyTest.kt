package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource.Trial
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

class WorkspaceRepairCopyTest {

    private val testThreads = SkillTestDispatchers()

    private val io = testThreads.io
    private val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
    private val source = "src/main/kotlin/Invoice.kt"
    private val added = "src/test/kotlin/InvoiceTest.kt"
    private val untouched = "src/main/kotlin/Order.kt"
    private val baseline = "val total = 100\n"
    private val worker = "val total = missing\n"
    private val corrected = "val total = 120\n"
    private val variant = mapOf("AGENTS.md" to "Updated guidance.")

    @Test
    fun onlyTheLeasedCopyChangesAndArtifactsUseTheOriginalBaseline() = exercise { trial, project ->
        val before = trial.capture()
        val hash = workspace.fingerprint(trial.directory)
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertEquals(worker, trial.repairSources(copy, setOf(source))?.get(source))
            val result = assertNotNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
            assertEquals(before.changedFiles.toSet(), result.changedFiles.toSet())
            assertEquals(mapOf("AGENTS.md" to "Original guidance."), result.configurationBefore)
            assertTrue("-$baseline" in result.implementationDiff)
            assertTrue("+$corrected" in result.implementationDiff)
            assertFalse(worker in result.implementationDiff)
            assertTrue(added in result.implementationDiff)
            assertEquals(corrected, Files.readString(Path.of(copy, source)))
            assertEquals(setOf(source), trial.compareCopy(copy).changedFiles.toSet())
            assertNull(trial.repairCopy(copy, mapOf(source to corrected), mapOf(source to worker)))
        }
        assertEquals(worker, Files.readString(project.resolve(source)))
        assertEquals(before, trial.capture())
        assertEquals(hash, workspace.fingerprint(trial.directory))
    }

    @Test
    fun transactionalRunCanRepairANewTestWithoutEditEvents() = exercise(transactional = true) { trial, project ->
        val original = Files.readString(project.resolve(added))
        val fixed = original.replace("listOf(", "listOf<Int>(")
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertEquals(original, trial.repairSources(copy, setOf(added))?.get(added))
            val result = assertNotNull(trial.repairCopy(copy, mapOf(added to original), mapOf(added to fixed)))
            assertEquals(setOf(source, added), result.changedFiles.toSet())
            assertTrue(fixed in result.implementationDiff)
            assertTrue(worker in result.implementationDiff)
            assertEquals(original, Files.readString(project.resolve(added)))
        }
    }

    @Test
    fun readsThirtyTwoFilesButChangesOnlyThreeOfThem() = exercise(transactional = true) { trial, project ->
        val others = (1..30).associate { "src/main/kotlin/Price$it.kt" to "val price$it = cost$it\n" }
        for ((name, text) in others) Files.writeString(project.resolve(name), text)
        val selected = setOf(source, added) + others.keys
        val before = trial.capture()
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertNull(trial.repairSources(copy, selected + untouched))
            val all = assertNotNull(trial.repairSources(copy, selected))
            assertEquals(selected, all.keys)
            val third = others.keys.first()
            val expected = all.filterKeys { it in setOf(source, added, third) }
            val replacements = mapOf(
                source to corrected,
                added to all.getValue(added).replace("listOf(", "listOf<Int>("),
                third to "val price1 = total\n",
            )
            val repaired = assertNotNull(trial.repairCopy(copy, expected, replacements))
            assertEquals(before.changedFiles, repaired.changedFiles)
            assertEquals(before.configurationBefore, repaired.configurationBefore)
            for ((name, text) in all) {
                assertEquals(replacements[name] ?: text, Files.readString(Path.of(copy, name)))
                assertEquals(text, Files.readString(project.resolve(name)))
            }
            assertNull(trial.repairSources(copy, selected))
        }
        assertEquals(before, trial.capture())
    }

    @Test
    fun editReceiptsVerifyBothChangesAndAllowOneWriterPerCopy() = exercise { trial, _ ->
        val selected = setOf(source, added)
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertNull(trial.repairSources(copy, setOf()))
            assertNull(trial.repairSources(copy, selected + untouched))
            val expected = assertNotNull(trial.repairSources(copy, selected))
            val replacements = mapOf(source to corrected, added to "val expected = listOf<Int>(10)\n")
            val writes = coroutineScope {
                List(2) { async { trial.repairCopy(copy, expected, replacements) } }.awaitAll()
            }
            assertEquals(1, writes.count { it != null })
            assertEquals(selected, trial.compareCopy(copy).changedFiles.toSet())
            assertNull(trial.repairSources(copy, selected))
        }
    }

    @Test
    fun rejectsMismatchedKeysStaleValuesAndUnsafeSecondChangeBeforeWriting() = exercise { trial, project ->
        val expected = mapOf(source to worker, added to Files.readString(project.resolve(added)))
        val changes = mapOf(source to corrected, added to "val expected = listOf<Int>(10)\n")
        val cases = listOf(
            mapOf<String, String>() to mapOf(),
            expected to changes.minus(added),
            expected.minus(added) to changes,
            (expected + (added to "stale")) to changes,
            expected to (changes + (added to "password=abcdefghijklmnop")),
            expected to (changes + (added to "")),
        )
        for ((old, next) in cases) {
            workspace.isolated(trial.directory, copyProject = true) { copy ->
                assertEquals(expected, trial.repairSources(copy, expected.keys))
                assertNull(trial.repairCopy(copy, old, next))
                assertNull(trial.repairCopy(copy, expected, changes))
                assertNull(trial.repairSources(copy, expected.keys))
                for ((name, text) in expected) assertEquals(text, Files.readString(Path.of(copy, name)))
            }
        }
    }

    @Test
    fun rejectsFourthChangeEvenWhenAllPreimagesWereReviewed() = exercise(transactional = true) { trial, project ->
        val extras = setOf("A.kt", "B.kt")
        for (name in extras) Files.writeString(project.resolve(name), worker)
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            val expected = assertNotNull(trial.repairSources(copy, setOf(source, added) + extras))
            assertNull(trial.repairCopy(copy, expected, expected.mapValues { corrected }))
            assertEquals(worker, Files.readString(Path.of(copy, source)))
        }
    }

    @Test
    fun cannotChangeAnUnreviewedFileOrTamperWithAReadOnlyPreimage() = exercise { trial, project ->
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertNotNull(trial.repairSources(copy, setOf(source)))
            val test = Files.readString(project.resolve(added))
            assertNull(trial.repairCopy(copy, mapOf(added to test), mapOf(added to corrected)))
            assertEquals(test, Files.readString(Path.of(copy, added)))
        }
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertNotNull(trial.repairSources(copy, setOf(source, added)))
            Files.writeString(Path.of(copy, added), "tampered")
            assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
            assertEquals(worker, Files.readString(Path.of(copy, source)))
        }
    }

    @Test
    fun rejectsWrongInputsAndAttemptsWithoutAReceipt() = exercise { trial, project ->
        assertNull(trial.repairSources(trial.directory, setOf(source)))
        workspace.isolated(trial.directory, copyProject = false) { empty ->
            assertNull(trial.repairSources(empty, setOf(source)))
        }
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            val target = Path.of(copy, source)
            assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
            for (path in listOf(untouched, "../Invoice.kt", "src/../$source", source + ".old", target.toString())) {
                assertNull(trial.repairSources(copy, setOf(path)))
            }
            assertEquals(worker, trial.repairSources(copy, setOf(source))?.get(source))
            assertNull(trial.repairCopy(copy, mapOf(source to baseline), mapOf(source to corrected)))
            assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
            assertEquals(worker, Files.readString(target))
        }
        assertEquals(worker, Files.readString(project.resolve(source)))
    }

    @Test
    fun replacementDirectoryWithIdenticalContentsCannotReuseTheLease() = exercise { trial, _ ->
        workspace.isolated(trial.directory, copyProject = true) { first ->
            val expected = assertNotNull(trial.repairSources(first, setOf(source)))
            workspace.isolated(trial.directory, copyProject = true) { second ->
                val leased = Path.of(first)
                val replacement = Path.of(second)
                val parked = leased.resolveSibling("${leased.fileName}-parked")
                Files.move(leased, parked)
                try {
                    Files.move(replacement, leased)
                    try {
                        assertFailsWith<IllegalStateException> { trial.compareCopy(first) }
                        assertNull(trial.repairCopy(first, expected, mapOf(source to corrected)))
                        assertEquals(worker, Files.readString(leased.resolve(source)))
                    } finally {
                        Files.move(leased, replacement)
                    }
                } finally {
                    Files.move(parked, leased)
                }
                assertEquals(worker, Files.readString(leased.resolve(source)))
            }
        }
    }

    @Test
    fun cleanupLeavesTheReplacementAtTheOriginalPathIntact() = runBlocking {
        val sandbox = Files.createTempDirectory("heartbeat-copy-identity-").toRealPath()
        try {
            val root = Files.createDirectory(sandbox.resolve("project"))
            val isolated = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io), sandbox)
            val marker = isolated.isolated(root.toString(), copyProject = true, forDraft = true) { directory ->
                val copy = Path.of(directory)
                assertTrue(isolated.isDraftCopy(directory))
                assertEquals(sandbox, copy.parent)
                Files.move(copy, sandbox.resolve("original"))
                val replacement = Files.createDirectory(copy)
                assertFalse(isolated.isDraftCopy(directory))
                Files.writeString(replacement.resolve("marker"), "keep")
            }
            assertEquals("keep", Files.readString(marker))
        } finally {
            sandbox.toFile().deleteRecursively()
        }
    }

    @Test
    fun repairLimitCountsUtf8BytesAndDoesNotTruncateTheReport() = exercise { trial, project ->
        val atLimit = "я".repeat(32_768)
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            val expected = assertNotNull(trial.repairSources(copy, setOf(source)))
            val report = assertNotNull(trial.repairCopy(copy, expected, mapOf(source to atLimit)))
            assertEquals(atLimit, Files.readString(Path.of(copy, source)))
            assertTrue(atLimit in report.implementationDiff)
        }
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            val expected = assertNotNull(trial.repairSources(copy, setOf(source)))
            assertNull(trial.repairCopy(copy, expected, mapOf(source to atLimit + "x")))
            assertEquals(worker, Files.readString(Path.of(copy, source)))
        }
        assertEquals(worker, Files.readString(project.resolve(source)))
    }

    @Test
    fun rejectsSecretHugeEmptyOrRevertedReplacement() = exercise { trial, _ ->
        for (value in listOf("password=abcdefghijklmnop", "я".repeat(33_000), "", "a\u0000", worker, baseline)) {
            workspace.isolated(trial.directory, copyProject = true) { copy ->
                assertEquals(worker, trial.repairSources(copy, setOf(source))?.get(source))
                assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to value)))
            }
        }
    }

    @Test
    fun changesToOtherFilesIncludingHiddenAndOmittedPathsInvalidateTheLease() = exercise { trial, _ ->
        for (name in listOf(untouched, "AGENTS.md", ".env", "build/other.txt", "extra.kt")) {
            workspace.isolated(trial.directory, copyProject = true) { copy ->
                assertEquals(worker, trial.repairSources(copy, setOf(source))?.get(source))
                val file = Path.of(copy, name)
                Files.createDirectories(file.parent)
                Files.writeString(file, "Another modification")
                assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
                assertEquals(worker, Files.readString(Path.of(copy, source)))
            }
        }
    }

    @Test
    fun rejectsChangedProjectEvenWhenReplacementSourceIsUntouched() = exercise(transactional = true) { trial, project ->
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertEquals(worker, trial.repairSources(copy, setOf(source))?.get(source))
            val other = project.resolve(untouched)
            val text = Files.readString(other)
            Files.writeString(other, "outside edit")
            assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
            assertEquals("outside edit", Files.readString(other))
            assertEquals(worker, Files.readString(Path.of(copy, source)))
            Files.writeString(other, text)
        }
    }

    @Test
    fun rejectsLinksAndFileModeChangesWithoutTouchingTheirTarget() = exercise { trial, project ->
        if (!Files.getFileStore(project).supportsFileAttributeView("posix")) return@exercise
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            val file = Path.of(copy, source)
            Files.delete(file)
            Files.createSymbolicLink(file, project.resolve(source))
            assertNull(trial.repairSources(copy, setOf(source)))
        }
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            assertEquals(worker, trial.repairSources(copy, setOf(source))?.get(source))
            val file = Path.of(copy, untouched)
            Files.setPosixFilePermissions(file, Files.getPosixFilePermissions(file) + PosixFilePermission.OWNER_EXECUTE)
            assertNull(trial.repairCopy(copy, mapOf(source to worker), mapOf(source to corrected)))
        }
        assertEquals(worker, Files.readString(project.resolve(source)))
    }

    @Test
    fun rejectsEvenModifiedBuildOrSettingsFiles() = exercise(transactional = true) { trial, project ->
        val paths = listOf("build.gradle.kts", "buildSrc/Task.kt", "vite.config.ts", "settings.js", "notes.txt")
        for (name in paths) {
            Files.createDirectories(project.resolve(name).parent)
            Files.writeString(project.resolve(name), "edited")
        }
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            for (name in paths) assertNull(trial.repairSources(copy, setOf(name)))
        }
    }

    private fun exercise(transactional: Boolean = false, action: suspend (Trial, Path) -> Unit) = runBlocking {
        val project = Files.createTempDirectory("heartbeat-repair-").toRealPath()
        val root = project.toString()
        val folder = workspace.temporary(root)
        try {
            Files.createDirectories(project.resolve(source).parent)
            Files.writeString(project.resolve("AGENTS.md"), "Original guidance.")
            Files.writeString(project.resolve(source), baseline)
            Files.writeString(project.resolve(untouched), "val order = 42")
            val hash = workspace.fingerprint(root)
            workspace.prepare(folder, root, hash, transactional = transactional)
            val trial = workspace.variant(folder, variant)
            Files.writeString(project.resolve(source), worker)
            Files.createDirectories(project.resolve(added).parent)
            Files.writeString(project.resolve(added), "val expected = listOf(10)\n")
            if (!transactional) trial.edited(setOf(source, added))
            action(trial, project)
            workspace.recover(folder, root, hash, applied = false)
            assertEquals(hash, workspace.fingerprint(root))
        } finally {
            workspace.clean(folder)
            project.toFile().deleteRecursively()
        }
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog.Option
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class TaskCheckDataSourceImplTest {

    private val testThreads = SkillTestDispatchers()

    private val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
    private val tasks = TaskCheckDataSourceImpl(testThreads.io, workspace)
    private val probe = TaskCheck(
        title = "One visible message",
        path = "ui/src/jvmTest/kotlin/demo/ErrorTest.kt",
        text = "failure",
        count = 1,
        fixture = "showsMessage",
    )

    @Test
    fun catalogueMatchesReplayableTestsAndOmitsUntrustedSources() = exercise { folder ->
        val original = fixture(folder)
        val test = folder.resolve(probe.path)
        Files.writeString(test.resolveSibling("NoMount.kt"), original.replace("setContent", "helper"))
        val hidden = folder.resolve("private").resolve(probe.path)
        Files.createDirectories(hidden.parent)
        Files.writeString(hidden, original)
        val index = tasks.fixtures(folder.toString())
        assertEquals(mapOf(probe.path to listOf(probe.fixture)), index.methods)
        val preview = index.previews.getValue(probe.path)
        assertTrue("Screen()" in preview)
        assertFalse("oldAssertion" in preview)
        Files.writeString(test, original.replace("setContent", "noMount"))
        assertTrue(tasks.fixtures(folder.toString()).methods.isEmpty())
    }

    @Test
    fun countsNonoverlappingLiteralsAndRefusesMissingOrPrivateFiles() = exercise { folder ->
        val file = folder.resolve("Sample.kt")
        Files.writeString(file, "abc abc abc a*c")
        val test = probe.copy(fixture = "", path = "Sample.kt", text = "a*c")
        val root = folder.toString()
        assertEquals(1, tasks.count(root, test))
        assertEquals(3, tasks.count(root, test.copy(text = "abc")))
        assertEquals(0, tasks.count(root, test.copy(text = "absent")))
        for (path in listOf("missing.kt", "./Sample.kt", "folder/../Sample.kt", file.toString(), ".env")) {
            assertNull(tasks.count(root, test.copy(path = path, count = 0)))
        }
        if (File.separatorChar == '/') {
            Files.createSymbolicLink(folder.resolve("Link.kt"), file)
            assertNull(tasks.count(root, test.copy(path = "Link.kt")))
        }
        Files.writeString(file, "token api_key=abcdefghijklmnop")
        assertNull(tasks.count(root, test))
    }

    @Test
    fun probeUsesTrustedInitializationAndTreatsAllSelectorsAsData() = exercise { folder ->
        val original = fixture(folder)
        val injected = probe.copy(text = "danger\\text\n\"\$x", click = "button\"); inventedCall() //")
        val root = folder.toString()
        val job = assertNotNull(tasks.stage(root, injected, original))
        val copy = folder.resolve(probe.path).parent.resolve("${job.name}.kt")
        val generated = Files.readString(copy)
        assertTrue("setContent" in generated)
        assertTrue("captureToImage" in generated)
        assertTrue("performClick()" in generated)
        assertFalse("oldAssertion" in generated)
        assertFalse("inventedCall" in generated)
        assertFalse("danger" in generated)
        assertEquals(original, Files.readString(folder.resolve(probe.path)))
        assertNull(tasks.observe(root, job).count)
        Files.writeString(folder.resolve(job.name).resolve("count"), "2")
        Files.writeString(folder.resolve(job.name).resolve("screen.png"), "not an image")
        val result = tasks.observe(root, job)
        assertEquals(2, result.count)
        assertNull(result.image)
        assertNull(tasks.stage(root, probe.copy(fixture = "notATest"), original))
        assertNull(tasks.stage(root, probe.copy(path = "ui/src/jvmMain/kotlin/demo/Error.kt"), original))
    }

    @Test
    fun readsTheOriginalTestEvenIfTheWorkerEditsIt() = exercise { folder ->
        val root = folder.toString()
        val original = fixture(folder)
        val directory = workspace.temporary(root)
        try {
            val hash = workspace.fingerprint(root)
            workspace.prepare(directory, root, hash, transactional = true)
            val trial = workspace.variant(directory, mapOf())
            Files.writeString(folder.resolve(probe.path), "changed by worker")
            assertEquals(original, trial.originalTest(probe.path))
            assertNull(trial.originalTest("../../outside.kt"))
            workspace.recover(directory, root, hash, applied = false)
            assertEquals(original, Files.readString(folder.resolve(probe.path)))
        } finally {
            workspace.clean(directory)
        }
    }

    @Test
    fun ignoresLinksOutsideTestOutputAndInvalidFrames() = exercise { folder ->
        val screenshots = Files.createDirectories(folder.resolve("ui/build/screenshots"))
        val fake = Files.writeString(screenshots.resolve("fake.png"), "PNG")
        if (File.separatorChar == '/') Files.createSymbolicLink(screenshots.resolve("link.png"), fake)
        val target = Option("ui", "Tests", "ui", "test")
        assertTrue(tasks.screenshots(folder.toString(), target).isEmpty())
    }

    private fun fixture(folder: Path): String {
        val source = """
            package demo

            import kotlin.test.Test

            class ErrorTest {
                @Test
                fun showsMessage() = runComposeUiTest {
                    setContent {
                        Screen()
                    }
                    oldAssertion()
                }
            }
        """.trimIndent()
        val test = folder.resolve(probe.path)
        Files.createDirectories(test.parent)
        Files.writeString(test, source)
        return source
    }

    private fun exercise(block: suspend (Path) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("heartbeat-check-").toRealPath()
        try {
            block(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}

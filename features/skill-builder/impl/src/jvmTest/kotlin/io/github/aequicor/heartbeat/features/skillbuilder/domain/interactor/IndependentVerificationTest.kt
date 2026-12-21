package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog.Option
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class IndependentVerificationTest {

    private val testThreads = SkillTestDispatchers()

    private val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
    private val target = Option("gradle:ui:jvmTest", "Тесты", "ui", "./gradlew :ui:jvmTest")
    private val file = "ui/src/jvmTest/kotlin/example/ScreenTest.kt"
    private val existing = TaskCheck("Visible", file, "one", 1, fixture = "show")
    private val tasks = listOf(
        existing,
        existing.copy(title = "Distinct", counterexample = true, text = "two", count = 2),
        existing.copy(title = "Missing", fixture = "missing", count = 0),
        TaskCheck("Static", "ui/Screen.kt", "item", 2),
        TaskCheck("Uncovered state", "", "", 0, uncovered = true),
    )

    @Test
    fun frozenFixturesRunTogetherWithoutChangingTheProjectOrTrustingTheWorkersTest() = runBlocking {
        val work = Files.createTempDirectory("heartbeat-frozen-").toRealPath()
        val root = work.toString()
        val journal = workspace.temporary(root)
        val copies = mutableListOf<Path>()
        try {
            seed(work)
            val hash = workspace.fingerprint(root)
            workspace.prepare(journal, root, hash, transactional = true)
            val trial = workspace.variant(journal, mapOf())
            Files.writeString(work.resolve(file), "worker test")
            Files.writeString(work.resolve("ui/Screen.kt"), "item item")
            val checker = VerificationInteractor(
                workspace, simulateRunner(copies), ProjectCheckCatalog { listOf(target) },
                TaskCheckDataSourceImpl(testThreads.io, workspace),
            ) {}
            val input = Experiment("project", taskChecks = tasks)
            val snapshot = ExecutionSnapshot(input, hash, availableChecks = listOf(target.id))
            val evidence = checker.check(snapshot, trial, trial.capture()).getOrThrow()

            assertEquals(listOf(true, false, true, null, true, null), evidence.outcomes.map { it.passed })
            assertEquals(tasks.map { it.label }, evidence.outcomes.filter { it.control }.map { it.label })
            assertEquals(2, copies.distinct().size)
            assertTrue(copies.none { Files.exists(it) })
            assertEquals("worker test", Files.readString(work.resolve(file)))
            workspace.recover(journal, root, hash, applied = false)
            assertEquals(hash, workspace.fingerprint(root))
        } finally {
            workspace.clean(journal)
            work.toFile().deleteRecursively()
        }
    }

    private fun simulateRunner(copies: MutableList<Path>) = CheckDataSource { path, command ->
        val directory = Path.of(path)
        copies.add(directory)
        assertEquals("worker test", Files.readString(directory.resolve(file)))
        if (command != target.command) {
            val pattern = Regex("[*][.]HeartbeatProbe[a-f0-9]{32}Test")
            val probes = pattern.findAll(command).map { it.value.drop(2) }.toList()
            assertEquals(2, probes.size)
            probes.forEach { name ->
                val code = Files.readString(directory.resolve(file).parent.resolve("$name.kt"))
                assertTrue("Original()" in code)
                assertFalse("worker test" in code)
                Files.writeString(directory.resolve(name).resolve("count"), "2")
            }
        }
        CheckDataSource.Outcome(0, "OK")
    }

    private fun seed(work: Path) {
        Files.createDirectories(work.resolve(file).parent)
        Files.writeString(work.resolve("ui/Screen.kt"), "item")
        Files.writeString(work.resolve(file), """
            package example

            class ScreenTest {
                @Test fun show() = runDesktopComposeUiTest(800, 600) {
                    setContent { Original() }
                }
            }
        """.trimIndent())
    }
}

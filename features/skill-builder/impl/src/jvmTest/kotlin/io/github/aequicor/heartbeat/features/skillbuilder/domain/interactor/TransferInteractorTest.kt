package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Charge
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class TransferInteractorTest {

    private val testThreads = SkillTestDispatchers()

    private val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
    private val main = Experiment(
        "project", id = "primary", prompt = "main-question", expected = "main-expected", engine = "worker",
        assessment = EngineProfile("judge", mode = "read-only"),
    )
    private val alternate = Experiment(
        "project", prompt = "other task", expected = "independent expectation", engine = "not-selected",
        promptDetails = Experiment.Details(mapOf("source.txt" to "input only")),
        expectedDetails = Experiment.Details(mapOf("result.txt" to "holdout answer")),
        rubric = Rubric(listOf(Criterion(title = "distinct check", gate = 3))),
        executorRules = "unrelated instructions", instructions = AgentInstructions(evaluation = "holdout example"),
    )
    private val snapshot = ExecutionSnapshot(main, "hash", id = "session", independentTask = alternate)
    private val calls = mutableListOf<String>()
    private val copies = mutableListOf<Path>()
    private var releases = 0
    private var edit: (Path) -> Unit = { Files.writeString(it.resolve("source.txt"), "fixed") }

    @Test
    fun usesOnlySelectedInputsAndFreshDirectoriesAndKeepsBothCharges() = exercise { trial ->
        val agent = ScriptedAgent("""{"rows":[{"id":1,"level":3,"evidence":"done"}],"regressions":[]}""")
        val checked = assertNotNull(TransferInteractor(workspace, agent).check(snapshot, trial, "run").getOrThrow())
        assertTrue(checked.outcome.control)
        assertEquals(VerificationOutcome.Transfer, checked.outcome.label)
        assertEquals(true, checked.outcome.passed)
        assertEquals(listOf(Charge(0.1, "USD"), Charge(0.2, "USD")), checked.charges)
        assertEquals(listOf("Перенос", "Оценка переноса"), calls)
        assertEquals(2, releases)
        assertEquals(2, copies.distinct().size)
        assertTrue(copies.none { Files.exists(it) })
        assertTrue(trial.capture().changedFiles.isEmpty())
    }

    @Test
    fun missingTransferLevelCallsOnlyTheJudgeAgain() = exercise { trial ->
        val agent = ScriptedAgent(
            """{"rows":[{"id":1,"level":null,"evidence":"missing"}],"regressions":[]}""",
            """{"rows":[{"id":1,"level":3,"evidence":"found"}],"regressions":[]}""",
        )
        val checked = assertNotNull(TransferInteractor(workspace, agent).check(snapshot, trial, "run").getOrThrow())
        assertEquals(listOf("Перенос", "Оценка переноса", "Оценка переноса"), calls)
        assertEquals(true, checked.outcome.passed)
        assertEquals(3, checked.charges.size)
        assertEquals(3, releases)
        assertEquals(3, copies.distinct().size)
        assertTrue(copies.none { Files.exists(it) })
    }

    @Test
    fun missingSelectionMakesNoExtraRequest() = exercise { trial ->
        val verifier = TransferInteractor(workspace, ScriptedAgent(""))
        assertNull(verifier.check(snapshot.copy(independentTask = null), trial, "run").getOrThrow())
        assertTrue(calls.isEmpty())
    }

    @Test
    fun emptyDiffIsUnknownAndDoesNotCallTheJudge() = exercise { trial ->
        edit = {}
        val verifier = TransferInteractor(workspace, ScriptedAgent(""))
        val checked = assertNotNull(verifier.check(snapshot, trial, "run").getOrThrow())
        assertNull(checked.outcome.passed)
        assertEquals(listOf("Перенос"), calls)
        assertEquals(listOf(Charge(0.1, "USD")), checked.charges)
    }

    @Test
    fun failedGateRegressionsAndIncompleteEvidenceAreKeptSeparate() = exercise { trial ->
        suspend fun result(text: String) =
            TransferInteractor(workspace, ScriptedAgent(text)).check(snapshot, trial, "run").getOrThrow()?.outcome
        val failed = result("""{"rows":[{"id":1,"level":2,"evidence":"api_key=abcdefghijklmnop"}],"regressions":[]}""")
        assertEquals(false, failed?.passed)
        assertFalse("abcdefghijklmnop" in assertNotNull(failed).detail)
        val regression = result("""{"rows":[{"id":1,"level":3,"evidence":"ok"}],"regressions":["lost action"]}""")
        assertEquals(false, regression?.passed)
        assertNull(result("broken")?.passed)
    }

    @Test
    fun cancellationStopsBeforeAssessmentAndDeletesTheCopy() = exercise { trial ->
        edit = { throw CancellationException("cancel") }
        assertFailsWith<CancellationException> {
            TransferInteractor(workspace, ScriptedAgent("")).check(snapshot, trial, "run")
        }
        assertEquals(listOf("Перенос"), calls)
        assertTrue(copies.none { Files.exists(it) })
    }

    @Test
    fun rejectsModifiedConfigurationAndNonLeasedPaths() = exercise { trial ->
        assertFailsWith<IllegalStateException> { trial.compareCopy(trial.directory) }
        edit = { Files.writeString(it.resolve("AGENTS.md"), "tampered") }
        val verifier = TransferInteractor(workspace, ScriptedAgent(""))
        assertTrue(verifier.check(snapshot, trial, "run").isFailure)
        assertEquals(listOf("Перенос"), calls)
        assertTrue(copies.none { Files.exists(it) })
    }

    private fun exercise(action: suspend (WorkspaceDataSource.Trial) -> Unit) = runBlocking {
        val work = Files.createTempDirectory("heartbeat-transfer-").toRealPath()
        val root = work.toString()
        val journal = workspace.temporary(root)
        try {
            Files.writeString(work.resolve("source.txt"), "original")
            val hash = workspace.fingerprint(root)
            workspace.prepare(journal, root, hash, transactional = true)
            val trial = workspace.variant(journal, mapOf("AGENTS.md" to "private-candidate"))
            action(trial)
            assertEquals("original", Files.readString(work.resolve("source.txt")))
            assertEquals("private-candidate", Files.readString(work.resolve("AGENTS.md")))
            workspace.recover(journal, root, hash, applied = false)
            assertEquals(hash, workspace.fingerprint(root))
        } finally {
            workspace.clean(journal)
            work.toFile().deleteRecursively()
        }
    }

    private inner class ScriptedAgent(
        private val response: String,
        private val supplement: String? = null,
    ) : AgentDataSource {

        override val engines = mapOf<String, String>()

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        override suspend fun verifyRelease(snapshot: String) {
            assertEquals("session", snapshot)
            releases++
        }

        override suspend fun discover(input: Experiment, folder: String) = error("unexpected")

        override suspend fun checkDelivery(experiment: String) = error("unexpected")

        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) =
            error("unexpected")

        override suspend fun ask(
            input: Experiment,
            directory: String,
            phase: String,
            prompt: PromptMessage,
            snapshot: String?,
            execution: String?,
            onEdited: suspend (Set<String>) -> Unit,
            isolatedReview: Boolean,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            calls.add(phase)
            val path = Path.of(directory)
            copies.add(path)
            assertEquals("primary", input.id)
            assertEquals("session", snapshot)
            assertEquals("run", execution)
            assertTrue(input.hypotheses.isEmpty())
            if (phase == "Перенос") {
                assertEquals("worker", input.engine)
                assertEquals("other task", prompt.text)
                assertEquals(listOf("input only"), input.attachments.values.toList())
                assertTrue(input.expected.isEmpty() && input.instructions.isEmpty())
                assertEquals("private-candidate", Files.readString(path.resolve("AGENTS.md")))
                edit(path)
                return Reply("private-worker-response", charge = Charge(0.1, "USD"))
            }
            assertEquals("judge", input.engine)
            assertTrue("holdout example" in prompt.text)
            assertTrue("<task>\nother task\n</task>" in prompt.body)
            assertTrue("all evaluator prose in the language of the original prompt" in prompt.contract)
            assertTrue(isolatedReview)
            assertEquals("fixed", Files.readString(path.resolve("source.txt")))
            for (text in listOf("other task", "fixed", "independent expectation", "holdout answer", "distinct check")) {
                assertTrue(text in prompt.text, text)
            }
            for (text in listOf("main-question", "main-expected", "private-worker-response", "private-candidate")) {
                assertFalse(text in prompt.text, text)
            }
            val extra = "Assess only the missing criteria" in prompt.text
            return Reply(
                if (extra) supplement ?: response else response, charge = Charge(0.2, "USD"),
                assessmentActions = setOf("verify-transfer"),
            )
        }
    }
}

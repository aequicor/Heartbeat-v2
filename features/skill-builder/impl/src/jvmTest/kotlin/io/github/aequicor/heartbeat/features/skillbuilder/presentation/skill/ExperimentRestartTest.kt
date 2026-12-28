package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.CloudFilesView
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal class ExperimentRestartTest : ExperimentFixture() {

    private suspend fun recoveredReviewSeries(dao: ExperimentDao, project: Path): ExecutionSnapshot {
        val before = dao.list().single()
        val variants = (1..3).map { Hypothesis("private-name-$it", "private-instructions-$it") }
        val input = before.copy(hypotheses = variants, revision = before.revision + 1)
        dao.save(input)
        val run = ExecutionSnapshot(input, "view:test", rubric = input.rubric, usesVariantPrompt = true)
        dao.begin(run, project.toString(), "old")
        val replies = variants.indices.map { "saved-review-$it" }
        variants.forEachIndexed { i, variant ->
            val done = i < 2
            val row = ExecutionResult(
                "slot-$i", variant.id, 1, response = if (done) replies[i] else "",
                activity = listOf(
                    ExecutionResult.Activity("out", "Исполнение", "message", replies[i], status = "done"),
                ),
                artifacts = ExecutionResult.Artifacts(missing = listOf("Агент не изменил текстовые файлы проекта.")),
                levels = listOf(1), evidence = listOf("old verdict"), gate = Gate.Failed,
                failure = if (done) null else ExecutionResult.Failure(
                    ExecutionResult.Failure.Stage.Execute, message = "ACP request timed out",
                ),
            )
            dao.start(run.id, row)
            dao.record(row)
            if (done) dao.verified(row.id) else dao.access {
                bindSession("worker", input.id, run.id, row.id, "Исполнение")
                addEvent("turn:complete", "turn_complete", null, "", "worker")
                acknowledge("worker")
                sessionClosed("worker")
                confirmClose("worker")
            }
        }
        dao.access {
            bindSession("published", input.id, run.id, "slot-0", "Оценка")
            addEvent("report:images", "report_images_v2", null, "{}", "published")
            acknowledge("published")
            addEvent("report:illustration:user.png", "report_illustration", null, "picture", "published")
            acknowledge("published")
            sessionClosed("published")
            confirmClose("published")
        }
        dao.release(run.id)
        return assertNotNull(dao.currentRun(input.id))
    }

    @Test
    fun continueAssessesOnlyTheRecoveredThirdReviewWhenReassessmentIsAlsoAvailable() = withAssistant {
        connection, dao, agent, project ->
        val saved = recoveredReviewSeries(dao, project)
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        val loaded = reopened.state.value
        assertEquals(SkillState.Step.Queue, loaded.step)
        assertEquals(SkillAction.Reassess(saved.id), loaded.reassessment?.action)
        val next = assertNotNull(loaded.continuation)
        assertEquals(SkillAction.ResumeEvaluation, next.action)
        reopened.dispatch(next.action)
        assertNull(reopened.state.value.failure)
        val updated = assertNotNull(dao.currentRun(saved.inputs.id))
        assertEquals(saved.id, updated.id)
        assertEquals(saved.results.take(2), updated.results.take(2))
        assertEquals("saved-review-2", updated.results.last().response)
        assertTrue(updated.results.last().restored)
        assertNull(updated.results.last().failure)
        assertEquals(0, agent.workers)
        assertEquals(1, agent.assessments)
        assertTrue("saved-review-2" in agent.assessmentPrompts.single())
        assertNull(reopened.state.value.continuation)
    }

    @Test
    fun reassessThreeSavedRepliesIncludingARecoveredTimeoutWithoutReplayingAnyWorker() = withAssistant {
        connection, dao, agent, project ->
        val saved = recoveredReviewSeries(dao, project)
        val input = saved.inputs
        val replies = input.hypotheses.indices.map { "saved-review-$it" }
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        val action = SkillAction.Reassess(saved.id)
        assertEquals(action, reopened.state.value.reassessment?.action)
        reopened.dispatch(action) // The fixture disconnects on the second assessment.
        assertNotNull(reopened.state.value.failure)
        assertEquals(saved, dao.currentRun(input.id))
        assertEquals("picture", dao.reportIllustrations(input.id, "slot-0")["user.png"])
        assertNull(dao.guardFor(project.toString()))
        reopened.dispatch(action)
        assertNull(reopened.state.value.failure)
        val updated = assertNotNull(dao.currentRun(input.id))
        assertEquals(saved.id, updated.id)
        assertEquals(saved.results.map { it.id }, updated.results.map { it.id })
        assertEquals(replies, updated.results.map { it.response })
        assertEquals("picture", dao.reportIllustrations(input.id, "slot-0")["user.png"])
        assertTrue(updated.results.all { it.restored && it.levels == listOf(3) && it.failure == null })
        assertEquals(0, agent.workers)
        assertEquals(5, agent.assessments)
        agent.assessmentPrompts.takeLast(3).forEachIndexed { i, prompt ->
            assertEquals(listOf(replies[i]), replies.filter { it in prompt })
            assertFalse("private-name" in prompt || "private-instructions" in prompt || "old verdict" in prompt)
        }
        assertEquals(SkillState.Step.Comparison, reopened.state.value.step)
        reopened.dispatch(SkillAction.Navigate(SkillState.Step.Queue))
        assertEquals(action, reopened.state.value.reassessment?.action)
        assertNull(reopened.state.value.continuation)
    }

    @Test
    fun restartCanAssessBeforeWindowsFinishesUnregisteringTheOldTrial() = withAssistant {
        connection, dao, agent, project ->
        if (project.fileSystem.separator != "\\") return@withAssistant
        val path = project.toString()
        val settings = ProjectSettingsDataSourceImpl(io)
        lateinit var oldView: CloudFilesView
        val original = WorkspaceDataSourceImpl(io, settings, project.parent) { source, owner, excluded ->
            CloudFilesView.open(source, owner, excluded).also { oldView = it }
        }
        val input = dao.list().single()
        val run = ExecutionSnapshot(input, original.executionFingerprint(path), rubric = input.rubric,
            usesVariantPrompt = true)
        val row = ExecutionResult(
            "review", input.selected.single().id, 1, response = "saved answer",
            assessmentReady = true, artifacts = ExecutionResult.Artifacts(),
            failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "ACP request timed out"),
        )
        val folder = original.temporary(path)
        original.exclusive(folder, path, run.fingerprint, "run") {
            dao.begin(run, path, folder)
            original.prepare(folder, path, run.fingerprint)
            original.variant(folder, mapOf())
            dao.start(run.id, row)
            dao.record(row)
            oldView.disconnect() // A process exit drops the provider but leaves its sync root registered.
        }
        val jobs = ArrayDeque<Runnable>()
        val restarted = WorkspaceDataSourceImpl(io, settings, project.parent, cleanupExecutor = { jobs.add(it) })
        val reopened = store(connection, dao, agent, restarted)
        try {
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.state.value
            assertNull(loaded.failure)
            assertFalse(loaded.blocked)
            assertNull(dao.guardFor(path))
            assertEquals(1, jobs.size)
            assertTrue(Files.exists(oldView.directory))
            assertEquals(SkillAction.ResumeEvaluation, loaded.continuation?.action)
            reopened.dispatch(SkillAction.ResumeEvaluation)
            assertNull(reopened.state.value.failure)
            assertEquals("saved answer", dao.currentRun(input.id)?.results?.single()?.response)
            assertEquals(0, agent.workers)
            assertEquals(1, agent.assessments)
        } finally {
            jobs.forEach { it.run() }
        }
        assertFalse(Files.exists(Path.of(folder)))
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
    }

    @Test
    fun executionHistoryOpensWhileAnotherStoreOwnsTheFolderAndDuringRecovery() = withAssistant {
        connection, dao, agent, project ->
        val input = dao.list().single()
        val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
        val path = project.toString()
        val folder = workspace.temporary(path)
        val snapshot = ExecutionSnapshot(input, "view:test", rubric = input.rubric, usesVariantPrompt = true)
        val row = ExecutionResult(
            "review", input.selected.single().id, 1,
            activity = listOf(ExecutionResult.Activity("reply", "Исполнение", "message", "saved", status = "done")),
            failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "ACP request timed out"),
        )
        val reopened = store(connection, dao, agent)
        workspace.exclusive(folder, path, snapshot.fingerprint, "run") {
            dao.begin(snapshot, path, folder)
            dao.start(snapshot.id, row)
            dao.record(row)
            reopened.dispatch(SkillAction.Load)
            val state = reopened.state.value
            assertTrue(state.blocked)
            assertEquals(ExecutionResult.Failure.Stage.Restore, state.failure?.stage)
            assertEquals(SkillState.Step.Queue, state.step)
            assertNull(state.continuation)
            reopened.dispatch(SkillAction.Navigate(SkillState.Step.Inputs))
            assertEquals(SkillState.Step.Inputs, reopened.state.value.step)
            reopened.dispatch(SkillAction.Navigate(SkillState.Step.Queue))
            assertEquals(state, reopened.state.value)
            assertEquals(row.activity, state.run?.results?.single()?.activity)
            assertEquals(snapshot.id, dao.guardFor(path)?.snapshot)
        }
        val checking = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        agent.onRecovery = {
            checking.complete(Unit)
            finish.await()
        }
        val next = store(connection, dao, agent)
        val loading = launch { next.dispatch(SkillAction.Load) }
        try {
            withTimeout(5_000) {
                checking.await()
                assertEquals(SkillState.Step.Queue, next.state.value.step)
                next.dispatch(SkillAction.Navigate(SkillState.Step.Inputs))
                assertEquals(SkillState.Step.Inputs, next.state.value.step)
                next.dispatch(SkillAction.Navigate(SkillState.Step.Queue))
                assertEquals(SkillState.Step.Queue, next.state.value.step)
                assertEquals(row.activity, next.state.value.run?.results?.single()?.activity)
                next.dispatch(SkillAction.Navigate(SkillState.Step.Inputs))
            }
        } finally {
            finish.complete(Unit)
            loading.join()
        }
        assertFalse(next.state.value.blocked)
        assertEquals(SkillState.Step.Inputs, next.state.value.step)
        assertEquals(SkillAction.ResumeRun, next.state.value.continuation?.action)
        assertEquals(0, agent.workers)
        assertEquals(0, agent.assessments)
    }

    @Test
    fun confirmedReviewWithCloseTimeoutResumesAtAssessmentWithoutReplayingTheTask() = withAssistant {
        connection, dao, agent, project ->
        val input = dao.list().single()
        val row = ExecutionResult(
            "review", input.selected.single().id, 1,
            failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "ACP request timed out"),
            activity = listOf(
                ExecutionResult.Activity("acp:review", "Исполнение", "message", "review done", status = "done"),
            ),
            artifacts = ExecutionResult.Artifacts(missing = listOf("Агент не изменил текстовые файлы проекта.")),
        )
        val snapshot = ExecutionSnapshot(input, "view:test", rubric = input.rubric, usesVariantPrompt = true)
        dao.begin(snapshot, project.toString(), "journal")
        dao.start(snapshot.id, row)
        dao.record(row)
        dao.access {
            bindSession("previous", input.id, snapshot.id, row.id, "Исполнение")
            addEvent("turn:complete", "turn_complete", null, "", "previous")
            acknowledge("previous")
            sessionClosed("previous")
            confirmClose("previous")
            bindSession("worker", input.id, snapshot.id, row.id, "Исполнение")
        }
        assertFalse(assertNotNull(dao.currentRun(input.id)).results.single().assessmentReady)
        dao.access {
            addEvent("turn:complete", "turn_complete", null, "", "worker")
            acknowledge("worker")
        }
        dao.access {
            sessionClosed("worker")
            confirmClose("worker")
        }
        dao.release(snapshot.id)
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(SkillAction.ResumeEvaluation, reopened.state.value.continuation?.action)
        reopened.dispatch(SkillAction.ResumeEvaluation)
        assertNull(reopened.state.value.failure)
        val result = assertNotNull(dao.currentRun(input.id)).results.single()
        assertTrue(result.restored)
        assertEquals("review done", result.response)
        assertTrue("review done" in agent.lastAssessment)
        assertEquals(0, agent.workers)
        assertEquals(1, agent.assessments)
    }

    @Test
    fun restartReopensTheInterruptedSeriesAndRetriesOnlyTheUnfinishedRepeat() = runBlocking {
        val temp = Files.createTempDirectory("skill-restart-").toRealPath()
        fun connect() = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("restart.db", HeartbeatDatabase.Schema)
        }
        val root = Files.createDirectory(temp.resolve("project"))
        val path = root.toString()
        Files.writeString(root.resolve("panel.kt"), "initial")
        var connection = connect()
        try {
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(path).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
            val variant = Hypothesis("Second", original, files = mapOf("AGENTS.md" to "local rules"))
            val input = Experiment(
                catalog.list().getOrThrow().single().id, prompt = original, engine = "test",
                hypotheses = listOf(variant), rubric = Rubric(listOf(Criterion(title = "one"))),
            )
            dao.save(input)
            val newer = Experiment(input.project)
            dao.save(newer)
            val run = ExecutionSnapshot(
                input, workspace.executionFingerprint(path), rubric = input.rubric, usesVariantPrompt = true,
            )
            val first = ExecutionResult("done", "baseline", 1, "saved response", gate = Gate.Passed)
            val pending = ExecutionResult("pending", variant.id, 1, failure = ExecutionResult.Failure(
                ExecutionResult.Failure.Stage.Capture, message = "CfAPI",
            ))
            interruptSeries(workspace, path, run, dao, first, pending)
            connection.driver.close()
            connection = connect()
            val saved = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(saved, rewrite = false).apply { firstRunHasRules = true }
            val reopened = store(connection, saved, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.state.value
            assertNull(loaded.failure)
            assertEquals(input.id, loaded.current?.id)
            assertEquals(SkillState.Step.Queue, loaded.step)
            assertEquals(0, agent.workers)
            assertEquals(SkillAction.ResumeRun, loaded.continuation?.action)
            reopened.dispatch(assertNotNull(loaded.continuation).action)
            val finished = reopened.state.value
            assertNull(finished.failure)
            val result = assertNotNull(finished.run)
            assertEquals(run.id, result.id)
            assertEquals(listOf(first.id, pending.id), result.results.map { it.id })
            assertEquals(first.copy(restored = true), result.results.first())
            assertEquals(2, result.completed)
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertNull(finished.continuation)
            val again = store(connection, saved, agent)
            again.dispatch(SkillAction.Load)
            assertEquals(newer.id, again.state.value.current?.id)
            assertEquals(SkillState.Step.Inputs, again.state.value.step)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private suspend fun interruptSeries(
        workspace: WorkspaceDataSourceImpl,
        path: String,
        run: ExecutionSnapshot,
        dao: ExperimentDao,
        first: ExecutionResult,
        pending: ExecutionResult,
    ) {
        val folder = workspace.temporary(path)
        workspace.exclusive(folder, path, run.fingerprint, "run") {
            dao.begin(run, path, folder)
            workspace.prepare(folder, path, run.fingerprint)
            dao.start(run.id, first)
            dao.record(first)
            dao.verified(first.id)
            dao.start(run.id, pending)
            dao.record(pending)
        }
    }
}

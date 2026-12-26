package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.PromptAttachmentDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.promptFiles
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.data.view.CloudFilesView
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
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
            original.variant(folder, emptyMap())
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
            val folder = workspace.temporary(path)
            val first = ExecutionResult("done", "baseline", 1, "saved response", gate = Gate.Passed)
            val pending = ExecutionResult("pending", variant.id, 1, failure = ExecutionResult.Failure(
                ExecutionResult.Failure.Stage.Capture, message = "CfAPI",
            ))
            workspace.exclusive(folder, path, run.fingerprint, "run") {
                dao.begin(run, path, folder)
                workspace.prepare(folder, path, run.fingerprint)
                dao.start(run.id, first)
                dao.record(first)
                dao.verified(first.id)
                dao.start(run.id, pending)
                dao.record(pending)
            }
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

    @Test
    fun assessmentOnlyRecoversAPreviousEmptyReplyAfterRestart() =
        recoverEmptyReply(keepJournal = false, crashBeforeRecord = false, detached = false)

    @Test
    fun assessmentOnlyAlsoWorksWithTheInterruptedTrialStillInstalled() =
        recoverEmptyReply(keepJournal = true, crashBeforeRecord = false, detached = false)

    @Test
    fun editReceiptsSurviveACrashBeforeThePatchWasRecorded() =
        recoverEmptyReply(keepJournal = true, crashBeforeRecord = true, detached = false)

    @Test
    fun restartDuringAssessmentDetachesTheLostSessionAndOffersContinuation() =
        recoverEmptyReply(keepJournal = true, crashBeforeRecord = false, detached = true)

    private fun recoverEmptyReply(keepJournal: Boolean, crashBeforeRecord: Boolean, detached: Boolean) = runBlocking {
        val temp = Files.createTempDirectory("skill-saved-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("saved.db", HeartbeatDatabase.Schema)
        }
        try {
            val root = Files.createDirectory(temp.resolve("project"))
            val path = root.toString()
            val source = root.resolve("panel.kt")
            Files.writeString(source, "original")
            Files.writeString(root.resolve("package.json"), """{"scripts":{"test":"test"}}""")
            val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(path).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val variant = Hypothesis("Saved", "worker-task", throughRepeatLimit = 2)
            val rubric = Rubric(listOf(Criterion(title = "Контрпример")))
            val input = Experiment(
                catalog.list().getOrThrow().single().id, prompt = original, engine = "test",
                skipBaseline = true, hypotheses = listOf(variant), rubric = rubric,
            )
            dao.save(input)
            val snapshot = ExecutionSnapshot(
                input, workspace.fingerprint(path), rubric = rubric,
                usesOriginalPrompt = true, availableChecks = listOf("npm:test"),
            )
            val folder = workspace.temporary(path)
            val row = ExecutionResult("old-run", variant.id, 1, variant = variant)
            stageInterruptedRun(workspace, folder, path, snapshot, dao, row, keepJournal, crashBeforeRecord)
            if (!keepJournal) {
                workspace.clean(folder)
                Files.writeString(source, "later user edit")
            }
            val agent = RecordedAgent(dao, rewrite = false)
            agent.detached = detached
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.state.value
            if (keepJournal) {
                assertTrue(loaded.canResumeGuardedEvaluation, loaded.failure.toString())
                assertEquals(SkillAction.ResumeEvaluation, loaded.continuation?.action)
                if (detached) assertNull(loaded.failure)
            } else {
                assertEquals(SkillAction.ResumeEvaluation, loaded.continuation?.action)
            }
            reopened.dispatch(SkillAction.ResumeEvaluation)
            checkRecovered(reopened, dao, snapshot, row, agent, keepJournal, source)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private suspend fun stageInterruptedRun(
        workspace: WorkspaceDataSourceImpl,
        folder: String,
        path: String,
        snapshot: ExecutionSnapshot,
        dao: ExperimentDao,
        row: ExecutionResult,
        keepJournal: Boolean,
        crashBeforeRecord: Boolean,
    ) {
        val source = Path.of(path).resolve("panel.kt")
        val variant = checkNotNull(row.variant)
        workspace.exclusive(folder, path, snapshot.fingerprint, "run") {
            dao.begin(snapshot, path, folder)
            workspace.prepare(folder, path, snapshot.fingerprint)
            val trial = workspace.variant(folder, variant.files)
            dao.start(snapshot.id, row)
            Files.writeString(source, "saved implementation")
            trial.edited(setOf("panel.kt"))
            val failed = ExecutionResult.Failure(
                ExecutionResult.Failure.Stage.Execute, message = "Нет ответа агента",
            )
            if (!crashBeforeRecord) {
                dao.record(row.copy(artifacts = trial.capture(), failure = failed, log = listOf("old log")))
            }
            if (!keepJournal) {
                workspace.recover(folder, path, snapshot.fingerprint, applied = false)
                dao.release(snapshot.id)
            }
        }
    }

    private suspend fun checkRecovered(
        reopened: SkillStore,
        dao: ExperimentDao,
        snapshot: ExecutionSnapshot,
        row: ExecutionResult,
        agent: RecordedAgent,
        keepJournal: Boolean,
        source: Path,
    ) {
        val variant = checkNotNull(row.variant)
        val input = snapshot.inputs
        val path = source.parent.toString()
        val state = reopened.state.value
        assertNull(state.failure)
        assertFalse(state.blocked)
        assertEquals(SkillState.Step.Comparison, state.step)
        assertEquals(row.id, state.comparedResult)
        val saved = assertNotNull(dao.currentRun(input.id))
        val assessed = saved.results.single()
        assertEquals(snapshot.id, saved.id)
        assertEquals(row.id, assessed.id)
        assertEquals(variant, assessed.variant)
        assertTrue(assessed.restored)
        assertEquals(100.0, assessed.quality)
        assertTrue("saved implementation" in agent.lastAssessment)
        assertFalse("later user edit" in agent.lastAssessment)
        assertEquals(0, agent.workers)
        assertEquals(1, agent.assessments)
        assertEquals(0, agent.plans)
        assertNull(dao.guardFor(path))
        assertEquals(if (keepJournal) "original" else "later user edit", Files.readString(source))
        if (!keepJournal) {
            assertEquals(Gate.Undetermined, assessed.gate)
            assertTrue("old log" in assessed.log)
            assertNull(assessed.finalOutcomes.single().passed)
        }
        assertEquals(SkillAction.ResumeRun, state.continuation?.action)
    }

    @Test
    fun draftProposalNeedsApprovalSurvivesRestartAndAppliesToDraftOnly() = runBlocking {
        val temp = Files.createTempDirectory("draft-proposal-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("proposal.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("package.json"), """{"scripts":{"test":"test"}}""")
            Files.writeString(project.resolve("panel.kt"), "panel")
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            agent.draftReply =
                """[{"name":"A","prompt":"Updated","description":"Новое описание","files":{"AGENTS.md":"New rules"}}]"""
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val draft = Hypothesis("A", original, description = "old", files = mapOf("AGENTS.md" to "Old rules"))
            store.dispatch(SkillAction.Draft(input.id, draft))
            store.dispatch(SkillAction.SendDraft(input.id, draft.copy(draft = "сделай новее")))
            val afterSend = assertNotNull(store.state.value.current)
            assertEquals(original, afterSend.drafts[draft.id]?.prompt)
            assertEquals(1, afterSend.drafts[draft.id]?.conversation?.size)
            assertEquals("Updated", afterSend.proposals[draft.id]?.prompt)
            assertTrue(afterSend.hypotheses.none { it.id == draft.id })

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = assertNotNull(reopened.state.value.current)
            assertEquals("Updated", loaded.proposals[draft.id]?.prompt)
            assertEquals("сделай новее", loaded.drafts[draft.id]?.conversation?.single()?.instruction)
            reviseAndReject(reopened, input, draft, agent, loaded)
            val afterAnswer = assertNotNull(reopened.state.value.current)
            agent.draftReply =
                """[{"name":"A","prompt":"Updated","description":"Новое описание","files":{"AGENTS.md":"New rules"}}]"""
            val answeredDraft = afterAnswer.drafts.getValue(draft.id)
            reopened.dispatch(SkillAction.SendDraft(input.id, answeredDraft.copy(draft = "сделай ещё лучше")))
            reopened.dispatch(SkillAction.ApproveDraftProposal(input.id, draft.id))
            val approved = assertNotNull(reopened.state.value.current)
            assertEquals("Updated", approved.drafts[draft.id]?.prompt)
            assertEquals("New rules", approved.drafts[draft.id]?.files?.get("AGENTS.md"))
            assertTrue(draft.id !in approved.proposals)
            assertTrue(approved.hypotheses.none { it.id == draft.id })

            val restarted = store(connection, dao, agent)
            restarted.dispatch(SkillAction.Load)
            val restored = assertNotNull(restarted.state.value.current)
            val confirmedDraft = restored.drafts.getValue(draft.id)
            assertEquals("Updated", confirmedDraft.prompt)
            restarted.dispatch(SkillAction.Commit(input.id, confirmedDraft))
            val committed = assertNotNull(restarted.state.value.current)
            assertEquals("Updated", committed.hypotheses.single { it.id == draft.id }.prompt)
            assertTrue(draft.id !in committed.drafts)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private suspend fun reviseAndReject(
        reopened: SkillStore,
        input: Experiment,
        draft: Hypothesis,
        agent: RecordedAgent,
        loaded: Experiment,
    ) {
        agent.draftReply = """[{"name":"A","prompt":"Updated 2","description":"","files":{}}]"""
        val pendingDraft = loaded.drafts.getValue(draft.id)
        reopened.dispatch(SkillAction.SendDraft(input.id, pendingDraft.copy(draft = "учти ещё")))
        val continued = assertNotNull(reopened.state.value.current)
        assertTrue("New rules" in agent.lastDraftPrompt)
        assertTrue("Новое описание" in agent.lastDraftPrompt)
        assertTrue("**Problem:**" in agent.lastDraftPrompt)
        assertTrue("**Scope:**" in agent.lastDraftPrompt)
        assertEquals("Updated 2", continued.proposals[draft.id]?.prompt)
        assertEquals("New rules", continued.proposals[draft.id]?.files?.get("AGENTS.md"))
        assertEquals("Новое описание", continued.proposals[draft.id]?.description)
        assertEquals(original, continued.drafts[draft.id]?.prompt)
        assertEquals(2, continued.drafts[draft.id]?.conversation?.size)

        reopened.dispatch(SkillAction.RejectDraftProposal(input.id, draft.id))
        val rejected = assertNotNull(reopened.state.value.current)
        assertTrue(draft.id !in rejected.proposals)
        assertEquals(original, rejected.drafts[draft.id]?.prompt)
        assertEquals(2, rejected.drafts[draft.id]?.conversation?.size)

        agent.draftReply = "Понял, продолжаем обсуждение."
        val rejectedDraft = rejected.drafts.getValue(draft.id)
        reopened.dispatch(SkillAction.SendDraft(input.id, rejectedDraft.copy(draft = "продолжим")))
        val afterAnswer = assertNotNull(reopened.state.value.current)
        assertTrue("New rules" !in agent.lastDraftPrompt)
        assertTrue(draft.id !in afterAnswer.proposals)
        assertEquals(original, afterAnswer.drafts[draft.id]?.prompt)
        assertEquals(3, afterAnswer.drafts[draft.id]?.conversation?.size)
    }

    @Test
    fun windowsLockedAssistantDirectoryDoesNotLoseThePngReplyOrPendingProposal() {
        if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) return
        withAssistant { connection, dao, agent, project ->
            val image = sampleImage()
            val png = samplePng()
            val file = project.parent.resolve("attachments").resolve(image.managedPath)
            Files.createDirectories(file.parent)
            Files.write(file, png)
            val files = PromptAttachmentDataSourceImpl(project.parent.toString(), io)
            val windows = Kernel32.INSTANCE
            var held: WinNT.HANDLE? = null
            lateinit var scratch: Path
            agent.onAssistantPrompt = { input, directory, prompt ->
                assertPng(image, input, directory, prompt, files, png)
                scratch = Path.of(directory).toRealPath()
                assertTrue(scratch != project && scratch.fileName.toString().startsWith("heartbeat-check-"))
                assertNull(held)
                held = holdDirectory(windows, directory)
            }
            agent.draftReply = """
                {"kind":"Proposal","message":"Проверил снимок","changes":{
                    "expected":"Совпадение с образцом","attachments":{"expected":["${image.id}"]}
                }}
            """.trimIndent()
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val originalInput = assertNotNull(store.state.value.current)
            val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
            val before = workspace.fingerprint(project.toString())
            try {
                val send = SkillAction.Assistant.Send(originalInput.id, "Сверь с изображением", listOf(image))
                withTimeout(15_000L) { store.dispatch(send) }
                assertNotNull(held)
                val proposal = store.proposal()
                assertTrue(Files.isDirectory(scratch), "Expected the Windows read handle to prevent root deletion.")
                val answer = store.state.value.assistant.messages.last { !it.user }
                assertEquals("Проверил снимок", answer.text)
                assertEquals("Совпадение с образцом", proposal.changes.single { it.id == "expected" }.after)
                val filesChange = proposal.changes.single { it.id == "expectedDetails" }
                assertEquals("", filesChange.before)
                assertEquals("Файлы · 1. example.png", filesChange.after)
                assertEquals(originalInput, dao.list().single())
                assertEquals("initial", Files.readString(project.resolve("panel.kt")))
                assertEquals(before, workspace.fingerprint(project.toString()))
                assertContentEquals(png, Files.readAllBytes(file))
            } finally {
                held?.let { assertTrue(windows.CloseHandle(it)) }
            }
            withTimeout(10_000L) {
                while (!Files.notExists(scratch)) delay(50L)
            }
        }
    }

    private fun holdDirectory(windows: Kernel32, directory: String): WinNT.HANDLE {
        val handle = windows.CreateFile(
            directory, WinNT.GENERIC_READ, WinNT.FILE_SHARE_READ or WinNT.FILE_SHARE_WRITE,
            null, WinNT.OPEN_EXISTING, WinNT.FILE_FLAG_BACKUP_SEMANTICS, null,
        )
        assertTrue(
            handle != null && handle != WinBase.INVALID_HANDLE_VALUE,
            "CreateFile failed with ${windows.GetLastError()}",
        )
        return handle
    }

    private fun samplePng() = Base64.decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )

    private fun sampleImage() = PromptAttachment(
        name = "example.png", mimeType = "image/png", sizeBytes = samplePng().size.toLong(),
        managedPath = "skill-builder/assistant/image/attachment.png",
    )

    private suspend fun assertPng(
        image: PromptAttachment,
        input: Experiment,
        directory: String,
        prompt: PromptMessage,
        files: PromptAttachmentDataSourceImpl,
        png: ByteArray,
    ) {
        assertEquals(listOf(image), prompt.attachedFiles)
        val sent = prompt.promptFiles(input, directory, embedded = true, imagePrompts = true, files)
        val resource = assertIs<PromptFile.Resource>(sent.single())
        assertEquals(image.name, resource.name)
        assertEquals("image/png", resource.mimeType)
        val binary = assertIs<PromptFile.Resource.Content.Binary>(resource.content)
        assertContentEquals(png, Base64.decode(binary.base64))
    }
}

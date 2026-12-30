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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal class ExperimentRecoveryTest : ExperimentFixture() {

    private val assessed = """{"rows":[{"id":1,"level":3,"evidence":"checked"}],"regressions":[]}"""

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
                // Both refinement rounds are spent: the recovered evaluation is the last repeat of the series.
                spentRounds = mapOf(variant.id to checkNotNull(variant.throughRepeatLimit)),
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
        assertNull(state.continuation)
    }

    @Test
    fun evaluationRecoveredFromALockedFolderContinuesWithTheQueuedHypotheses() = runBlocking {
        val temp = Files.createTempDirectory("skill-locked-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("locked.db", HeartbeatDatabase.Schema)
        }
        try {
            val root = Files.createDirectory(temp.resolve("project"))
            val path = root.toString()
            val source = Files.writeString(root.resolve("panel.kt"), "original")
            val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(path).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val variants = (1..3).map { Hypothesis("Saved $it", "worker-task-$it") }
            val input = Experiment(
                catalog.list().getOrThrow().single().id, prompt = original, engine = "test",
                skipBaseline = true, hypotheses = variants, rubric = Rubric(listOf(Criterion(title = "Контрпример"))),
            )
            dao.save(input)
            val snapshot = ExecutionSnapshot(
                input, workspace.fingerprint(path), rubric = input.rubric, usesVariantPrompt = true,
            )
            stageInterruptedSeries(workspace, path, source, snapshot, dao, variants)
            val agent = RecordedAgent(dao, rewrite = false).apply { assessmentScript = { assessed } }
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertTrue(reopened.state.value.blocked)
            assertEquals(SkillAction.ResumeEvaluation, reopened.state.value.continuation?.action)
            assertEquals(0, agent.workers)
            reopened.dispatch(SkillAction.ResumeEvaluation)
            checkQueueContinued(reopened, dao, input, variants, agent, path, source)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    /** The first repeat is assessed, the second waits for its evaluation and the third is still queued. */
    private suspend fun stageInterruptedSeries(
        workspace: WorkspaceDataSourceImpl,
        path: String,
        source: Path,
        snapshot: ExecutionSnapshot,
        dao: ExperimentDao,
        variants: List<Hypothesis>,
    ) {
        val done = ExecutionResult(
            "first", variants[0].id, 1, "saved-review-0", levels = listOf(3),
            evidence = listOf("old verdict"), gate = Gate.Passed,
        )
        val pending = ExecutionResult("second", variants[1].id, 1)
        val folder = workspace.temporary(path)
        workspace.exclusive(folder, path, snapshot.fingerprint, "run") {
            dao.begin(snapshot, path, folder)
            workspace.prepare(folder, path, snapshot.fingerprint)
            dao.start(snapshot.id, done)
            dao.record(done)
            dao.verified(done.id)
            val trial = workspace.variant(folder, variants[1].files)
            dao.start(snapshot.id, pending)
            Files.writeString(source, "saved implementation")
            trial.edited(setOf("panel.kt"))
            dao.record(pending.copy(
                response = "saved-review-1", artifacts = trial.capture(),
                failure = ExecutionResult.Failure(
                    ExecutionResult.Failure.Stage.Execute, message = "Нет ответа агента",
                ),
            ))
        }
    }

    private suspend fun checkQueueContinued(
        reopened: SkillStore,
        dao: ExperimentDao,
        input: Experiment,
        variants: List<Hypothesis>,
        agent: RecordedAgent,
        path: String,
        source: Path,
    ) {
        assertNull(reopened.state.value.failure, reopened.state.value.failure.toString())
        val state = reopened.state.value
        val saved = assertNotNull(dao.currentRun(input.id))
        assertEquals(listOf("first", "second"), saved.results.take(2).map { it.id })
        assertEquals("saved-review-1", saved.results[1].response)
        assertEquals(variants[2].id, saved.results.last().environment)
        assertTrue(saved.results.all { it.restored && it.failure == null })
        assertTrue("saved implementation" in agent.assessmentPrompts.first())
        assertEquals(1, agent.workers)
        assertEquals(2, agent.assessments)
        assertFalse(state.blocked)
        assertNull(dao.guardFor(path))
        assertEquals(SkillState.Step.Comparison, state.step)
        assertNull(state.continuation)
        assertEquals("original", Files.readString(source))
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
        lockedAssistantDirectory(bound = true)
        lockedAssistantDirectory(bound = false)
    }

    private fun lockedAssistantDirectory(bound: Boolean) {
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
                if (bound) assertEquals(project.toRealPath(), scratch)
                else assertTrue(scratch != project && scratch.fileName.toString().startsWith("heartbeat-check-"))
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
            if (!bound) store.dispatch(SkillAction.Create(":unbound:"))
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
                assertEquals(originalInput, dao.list().single { it.id == originalInput.id })
                assertEquals("initial", Files.readString(project.resolve("panel.kt")))
                assertEquals(before, workspace.fingerprint(project.toString()))
                assertContentEquals(png, Files.readAllBytes(file))
            } finally {
                held?.let { assertTrue(windows.CloseHandle(it)) }
            }
            if (bound) assertEquals(before, workspace.fingerprint(project.toString()))
            else withTimeout(10_000L) {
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

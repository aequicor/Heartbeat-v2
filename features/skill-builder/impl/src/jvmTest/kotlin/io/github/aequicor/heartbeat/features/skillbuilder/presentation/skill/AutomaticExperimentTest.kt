package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.PromptAttachmentDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.promptFiles
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.inputsChangedSinceGeneration
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.PreparationPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

class AutomaticExperimentTest {

    private val original = "Убери повторы"
    private val example = "Пример только для проверяющего"
    private val io = Dispatchers.IO

    @Test
    fun reviewedHypothesesStartIndependentChecksThenResumeOnlyTheMissingAssessment() = runSeries(rewrite = false)

    @Test
    fun resumedSeriesSendsAndReportsEachRefinedPromptWithoutChangingTheSource() = runSeries(rewrite = true)

    @Test
    fun disablingThroughHypothesesRunsEachVariantOnce() = runSeries(rewrite = false, through = false)

    @Test
    fun reportKeepsScreenshotsAfterSourceRemovalAndRecoversLegacyLinks() = runBlocking {
        val temp = Files.createTempDirectory("skill-report-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("report.db", HeartbeatDatabase.Schema)
        }
        val home = System.getProperty("user.home")
        try {
            System.setProperty("user.home", temp.toString())
            val screens = Files.createDirectories(temp.resolve("external-audit/output"))
            val file = screens.resolve("wide-system-menu.png")
            val legacy = screens.resolve("wide-share.png")
            val pixel = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
            )
            Files.write(file, pixel)
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("panel.kt"), "initial")
            SkillBuilderProjectCatalogImpl(connection, io).open(project.toString()).getOrThrow()
            val dao = ExperimentDao(
                connection, io, ReportImageMapper::capture, { it }, ReportImageMapper::recoverScreenshots,
            )
            val agent = RecordedAgent(dao, rewrite = false)
            val link = file.toFile().invariantSeparatorsPath
            val oldLink = legacy.toUri().toString()
            agent.report = "[Theme]($link) ![Share]($oldLink)"
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", examples = example, limit = 1,
                hypotheses = listOf(Hypothesis("A", original, files = emptyMap())),
                rubric = Rubric(listOf(Criterion(title = "one"))), skipBaseline = true, taskChecks = emptyList(),
            )))
            store.dispatch(SkillAction.RunExperiment)
            val run = assertNotNull(store.state.value.run)
            val execution = run.results.single().id
            Files.delete(file)
            val saved = assertNotNull(dao.reportImages(run.inputs.id, execution))
            assertTrue(saved.getValue(link).isNotEmpty())
            assertEquals("", saved.getValue(oldLink))
            Files.write(legacy, pixel)
            assertEquals(saved, dao.reportImages(run.inputs.id, execution))
            // Reproduce the pre-fix event format in this isolated test database.
            connection.driver.execute(
                null, "UPDATE skill_event SET kind = 'report_images' WHERE event_id = 'report:images'", 0,
            ).value
            store.dispatch(SkillAction.LoadReportImages(execution))
            val restored = assertNotNull(store.state.value.reportImages?.images)
            assertEquals(saved.getValue(link), restored[oldLink])
            Files.delete(legacy)
            assertEquals(restored, dao.reportImages(run.inputs.id, execution))
        } finally {
            System.setProperty("user.home", home)
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun existingCriteriaRunWithoutPlanningHardcodedChecks() = runBlocking {
        val temp = Files.createTempDirectory("skill-no-checks-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("no-checks.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("package.json"), """{"scripts":{"test":"test"}}""")
            Files.writeString(project.resolve("panel.kt"), "initial")
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val variant = Hypothesis("A", original, files = emptyMap())
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", examples = example, limit = 1,
                hypotheses = listOf(variant), rubric = Rubric(listOf(Criterion(title = "one"))),
                skipBaseline = true, taskChecks = emptyList(),
            )))
            store.dispatch(SkillAction.RunExperiment)
            val state = store.state.value
            assertNull(state.failure)
            assertNull(state.busy)
            assertEquals(0, agent.plans)
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertTrue(checkNotNull(state.run).inputs.taskChecks.isEmpty())
            assertTrue(checkNotNull(state.run).results.single().finalOutcomes.isEmpty())
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun preparationAgentSavesOnlyConfirmedNewExclusionsAndSharesTheConfig() = runBlocking {
        val temp = Files.createTempDirectory("skill-preparation-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString())
                .create("preparation.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.createDirectories(project.resolve("build"))
            Files.createDirectories(project.resolve("tmp"))
            Files.createDirectories(project.resolve("cache"))
            Files.writeString(project.resolve("package.json"), """{"scripts":{"test":"test"}}""")
            Files.writeString(project.resolve("panel.kt"), "initial")
            val settings = ProjectSettingsDataSourceImpl(io)
            settings.saveSettings(
                project.toString(),
                ProjectSettings(listOf(SnapshotExclusion("cache", SnapshotScope.Private))),
            )
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            agent.preparationReply =
                """{"paths":["build","tmp","cache","build","../outside","AGENTS.md","missing"]}"""
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", examples = example, limit = 1,
                hypotheses = listOf(Hypothesis("A", original, files = emptyMap())),
                rubric = Rubric(listOf(Criterion(title = "one"))),
                skipBaseline = true, taskChecks = emptyList(),
            )))
            store.dispatch(SkillAction.RunExperiment)
            val awaiting = store.state.value
            assertNull(awaiting.failure)
            assertNull(awaiting.busy)
            val pending = assertNotNull(awaiting.preparation)
            assertEquals(listOf("build", "tmp"), pending.candidates)
            assertEquals(setOf("build", "tmp"), pending.selected)
            assertEquals(
                listOf(SnapshotExclusion("cache", SnapshotScope.Private)),
                settings.settings(project.toString()).exclusions,
            )

            store.dispatch(SkillAction.TogglePreparationPath("build"))
            assertEquals(setOf("tmp"), assertNotNull(store.state.value.preparation).selected)
            store.dispatch(SkillAction.ConfirmPreparation)
            val done = store.state.value
            assertNull(done.failure, done.failure?.message)
            assertNull(done.preparation)
            assertNull(done.busy)
            assertEquals(1, agent.workers)
            assertEquals(
                listOf(
                    SnapshotExclusion("cache", SnapshotScope.Private),
                    SnapshotExclusion("tmp", SnapshotScope.Public),
                ),
                settings.settings(project.toString()).exclusions,
            )
            assertTrue("tmp" in Files.readString(project.resolve(".heartbeat/pub/skill-builder.json")))
            assertFalse("tmp" in Files.readString(project.resolve(".heartbeat/private/skill-builder.json")))

            val shared = WorkspaceDataSourceImpl(io, settings)
            val fingerprint = shared.fingerprint(project.toString())
            Files.writeString(project.resolve("tmp/generated.txt"), "later")
            assertEquals(fingerprint, shared.fingerprint(project.toString()))
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private fun runSeries(rewrite: Boolean, through: Boolean = true) = runBlocking {
        val temp = Files.createTempDirectory("skill-chain-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("auto.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("package.json"), """{"scripts":{"test":"test"}}""")
            Files.writeString(project.resolve("panel.kt"), "initial")
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite)
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = checkNotNull(store.state.value.current)
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", examples = example, limit = 1,
                throughHypothesesEnabled = through,
                conflictPolicy = ConflictPolicy.ContinueAndRestore,
            )))
            store.dispatch(SkillAction.Generate())
            val review = store.state.value
            assertEquals(SkillState.Step.Hypotheses, review.step)
            assertNull(review.failure)
            assertNull(review.busy)
            assertNull(review.run)
            val proposed = assertNotNull(review.current)
            assertEquals(1, proposed.hypotheses.size)
            assertEquals(proposed, dao.list().first())
            assertEquals(0, agent.plans)
            assertEquals(0, agent.workers)
            assertEquals(0, agent.assessments)
            store.dispatch(SkillAction.RunExperiment)
            val prepared = store.state.value
            assertNull(prepared.failure)
            assertNull(prepared.busy)
            assertEquals(SkillState.Step.Criteria, prepared.step)
            assertTrue(checkNotNull(prepared.current).rubric.criteria.isNotEmpty())
            assertTrue(checkNotNull(prepared.current).taskChecks.isEmpty())
            assertEquals(1, agent.plans)
            assertEquals(0, agent.workers)
            store.dispatch(SkillAction.RunExperiment)
            val stopped = store.state.value
            assertTrue(stopped.canResumeRun, stopped.failure.toString())
            val first = assertNotNull(stopped.run)
            assertEquals(1, first.completed)
            assertTrue(first.results.last().assessmentReady)
            if (rewrite) assertTrue(first.results.last().response.isEmpty())
            assertEquals(2, agent.workers)
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))

            val resumed = store(connection, dao, agent)
            resumed.dispatch(SkillAction.Load)
            assertTrue(resumed.state.value.canResumeRun)
            resumed.dispatch(SkillAction.ResumeRun)
            val state = resumed.state.value
            assertNull(state.failure)
            val report = assertNotNull(state.run)
            assertEquals(first.id, report.id)
            val expected = if (rewrite) listOf(original, "Версия 1", "Версия 2", "Версия 2")
            else List(if (through) 3 else 2) { original }
            assertEquals(through, report.inputs.hasThroughHypotheses)
            assertEquals(expected.size, report.completed)
            assertEquals(expected.size, agent.workers)
            assertEquals(expected, agent.prompts)
            assertEquals(original, report.inputs.prompt)
            assertEquals(agent.prompts, report.results.map { report.executionPrompt(it).text })
            assertEquals(1, agent.plans)
            assertEquals(expected.size + 1, agent.assessments)
            assertTrue(report.inputs.taskChecks.isEmpty())
            val failed = if (rewrite) 2 else 1
            assertTrue(report.results.take(failed).all { it.gate == Gate.Failed })
            assertTrue(report.results.drop(failed).all { it.gate == Gate.Passed })
            assertTrue(report.results.all { it.elapsedMillis != null && it.charges.size == 2 })
            assertTrue(report.results.all { !it.assessmentReady && it.pendingImages.isEmpty() })
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertNull(dao.guardFor(project.toString()))
            assertEquals(SkillState.Step.Comparison, state.step)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun changedInputsReplaceHypothesesAndUnchangedInputsAppend() = runBlocking {
        val temp = Files.createTempDirectory("regenerate-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("regenerate.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = checkNotNull(store.state.value.current)
            store.dispatch(SkillAction.Edit(input.copy(prompt = original, expected = "Ожидание", limit = 3)))
            store.dispatch(SkillAction.Generate())
            val first = assertNotNull(store.state.value.current)
            assertNull(store.state.value.failure)
            assertEquals(1, agent.generations)
            assertEquals(1, first.hypotheses.size)
            assertTrue(first.drafts.isEmpty())
            assertFalse(first.inputsChangedSinceGeneration)
            val firstId = first.hypotheses.single().id
            assertEquals(SkillState.Step.Hypotheses, store.state.value.step)

            store.dispatch(SkillAction.Edit(first.copy(expected = "Новое ожидание")))
            val changed = assertNotNull(store.state.value.current)
            assertTrue(changed.inputsChangedSinceGeneration)
            store.dispatch(SkillAction.Regenerate)
            val replaced = assertNotNull(store.state.value.current)
            assertNull(store.state.value.failure)
            assertEquals(2, agent.generations)
            assertEquals(1, replaced.hypotheses.size)
            assertTrue(replaced.hypotheses.single().id != firstId)
            assertFalse(replaced.inputsChangedSinceGeneration)
            assertEquals(replaced, dao.list().single { it.id == first.id })

            store.dispatch(SkillAction.Generate())
            val appended = assertNotNull(store.state.value.current)
            assertNull(store.state.value.failure)
            assertEquals(3, agent.generations)
            assertEquals(2, appended.hypotheses.size)
            assertTrue(firstId !in appended.hypotheses.map { it.id })
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun commonSettingsUpdateDraftsAndCardsUntilTheNextIndividualEdit() = runBlocking {
        val temp = Files.createTempDirectory("through-settings-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("settings.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            fun current() = assertNotNull(store.state.value.current)
            val seed = current().drafts.values.single()
            store.dispatch(SkillAction.Draft(current().id, seed.copy(name = "Черновик")))
            val custom = Hypothesis("Manual", original, selected = false)
            store.dispatch(SkillAction.Edit(current().copy(
                prompt = original, throughRepeatLimit = 5, hypotheses = listOf(custom),
            )))
            assertEquals(5, current().hypotheses.single().throughRepeatLimit)
            assertFalse(current().hypotheses.single().selected)
            assertEquals(5, current().drafts.values.single().throughRepeatLimit)
            store.dispatch(SkillAction.Edit(current().copy(hypotheses = listOf(custom.copy(throughRepeatLimit = 3)))))
            store.dispatch(SkillAction.Edit(current().copy(repeats = 4)))
            store.dispatch(SkillAction.Generate())
            assertNull(store.state.value.failure)
            assertEquals(listOf(3, 5), current().hypotheses.map { it.throughRepeatLimit })
            store.dispatch(SkillAction.Edit(current().copy(throughHypothesesEnabled = false)))
            assertTrue(current().hypotheses.all { it.throughRepeatLimit == null })
            assertNull(current().drafts.values.single().throughRepeatLimit)
            val restored = store(connection, dao, agent)
            restored.dispatch(SkillAction.Load)
            val saved = assertNotNull(restored.state.value.current)
            assertFalse(saved.throughHypothesesEnabled)
            assertEquals(5, saved.throughRepeatLimit)
            assertEquals(4, saved.repeats)
            restored.dispatch(SkillAction.Edit(saved.copy(throughHypothesesEnabled = true)))
            val enabled = assertNotNull(restored.state.value.current)
            assertEquals(listOf(5, 5), enabled.hypotheses.map { it.throughRepeatLimit })
            assertEquals(5, enabled.drafts.values.single().throughRepeatLimit)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun newExperimentInheritsTheLatestProjectRunSettingsAcrossRestarts() = runBlocking {
        val temp = Files.createTempDirectory("repeat-settings-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("settings.db", HeartbeatDatabase.Schema)
        }
        try {
            val catalog = SkillBuilderProjectCatalogImpl(connection, io)
            catalog.open(Files.createDirectory(temp.resolve("first")).toString()).getOrThrow()
            val project = catalog.list().getOrThrow().single().id
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            val profile = EngineProfile("test", model = "saved")
            val older = Experiment(project, repeats = 2, throughRepeatLimit = 3, generation = profile)
            dao.save(older)
            val latest = Experiment(
                project, prompt = original, limit = 6, skipBaseline = true, repeats = 4,
                throughHypothesesEnabled = false, throughRepeatLimit = 7,
                hypotheses = listOf(Hypothesis("Individual", original, throughRepeatLimit = 9)),
            )
            dao.save(latest)
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            store.dispatch(SkillAction.Create(":unbound:"))
            val other = assertNotNull(store.state.value.current)
            assertEquals(2, other.limit)
            assertFalse(other.skipBaseline)
            assertEquals(1, other.repeats)
            assertEquals(Hypothesis.DefaultThroughRepeatLimit, other.defaultThroughRepeatLimit)

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            reopened.dispatch(SkillAction.Select(older.id))
            reopened.dispatch(SkillAction.Create(project))
            val fresh = assertNotNull(reopened.state.value.current)
            assertNull(reopened.state.value.failure)
            assertEquals(project, fresh.project)
            assertEquals(6, fresh.limit)
            assertTrue(fresh.skipBaseline)
            assertEquals(4, fresh.repeats)
            assertFalse(fresh.throughHypothesesEnabled)
            assertEquals(7, fresh.throughRepeatLimit)
            assertNull(fresh.drafts.values.single().throughRepeatLimit)
            assertEquals(profile, fresh.generationProfile)
            assertTrue(fresh.prompt.isEmpty() && fresh.hypotheses.isEmpty())
            reopened.dispatch(SkillAction.Edit(fresh.copy(
                limit = 3, skipBaseline = false, throughHypothesesEnabled = true, throughRepeatLimit = 6,
            )))
            reopened.dispatch(SkillAction.Create(project))
            val enabled = assertNotNull(reopened.state.value.current)
            assertEquals(3, enabled.limit)
            assertFalse(enabled.skipBaseline)
            assertEquals(6, enabled.defaultThroughRepeatLimit)
            assertEquals(6, enabled.drafts.values.single().throughRepeatLimit)
            assertEquals(4, enabled.repeats)
            assertEquals(enabled, dao.list().first())
            assertEquals(latest, dao.list().single { it.id == latest.id })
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
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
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

    @Test
    fun windowsLockedAssistantDirectoryDoesNotLoseThePngReplyOrPendingProposal() {
        if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) return
        withAssistant { connection, dao, agent, project ->
            val png = Base64.decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
            )
            val image = PromptAttachment(
                name = "example.png", mimeType = "image/png", sizeBytes = png.size.toLong(),
                managedPath = "skill-builder/assistant/image/attachment.png",
            )
            val file = project.parent.resolve("attachments").resolve(image.managedPath)
            Files.createDirectories(file.parent)
            Files.write(file, png)
            val files = PromptAttachmentDataSourceImpl(project.parent.toString(), io)
            val windows = Kernel32.INSTANCE
            var held: WinNT.HANDLE? = null
            lateinit var scratch: Path
            agent.onAssistantPrompt = { input, directory, prompt ->
                assertEquals(listOf(image), prompt.attachedFiles)
                val sent = prompt.promptFiles(input, directory, embedded = true, imagePrompts = true, files)
                val resource = assertIs<PromptFile.Resource>(sent.single())
                assertEquals(image.name, resource.name)
                assertEquals("image/png", resource.mimeType)
                val binary = assertIs<PromptFile.Resource.Content.Binary>(resource.content)
                assertContentEquals(png, Base64.decode(binary.base64))
                scratch = Path.of(directory).toRealPath()
                assertTrue(scratch != project && scratch.fileName.toString().startsWith("heartbeat-check-"))
                assertNull(held)
                val handle = windows.CreateFile(
                    directory, WinNT.GENERIC_READ, WinNT.FILE_SHARE_READ or WinNT.FILE_SHARE_WRITE,
                    null, WinNT.OPEN_EXISTING, WinNT.FILE_FLAG_BACKUP_SEMANTICS, null,
                )
                assertTrue(
                    handle != null && handle != WinBase.INVALID_HANDLE_VALUE,
                    "CreateFile failed with ${windows.GetLastError()}",
                )
                held = handle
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

    @Test
    fun standaloneGeneratedSkillRunsAfterReopeningWithoutProjectRules() {
        val skill = """
            ---
            name: reference-fidelity-loop
            description: Compare an interface with the provided reference.
            ---

            Measure the rendered layout and correct visible differences.
        """.trimIndent()
        runWithGeneratedFile("skills/reference-fidelity-loop/SKILL.md", skill)
    }

    @Test
    fun longGeneratedProjectRulesCanRunAfterReopeningTheExperiment() {
        val addition = (1..12).joinToString("\n") {
            "Step $it. Compare the visible control with its reference and correct any mismatch."
        }
        runWithGeneratedFile("AGENTS.md", addition)
    }

    private fun runWithGeneratedFile(path: String, content: String) =
        withAssistant { connection, dao, agent, project ->
            agent.generationBatch = """
                [{"name":"Layout","prompt":"$original","files":{"$path":${Json.encodeToString(content)}}}]
            """.trimIndent()
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            wizard.dispatch(SkillAction.Edit(input.copy(
                throughHypothesesEnabled = false, repeats = 1, conflictPolicy = ConflictPolicy.ContinueAndRestore,
            )))
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val saved = dao.list().single().hypotheses.single()
            assertTrue(saved.generatedByAgent)
            assertEquals(mapOf<String, String?>(path to content), saved.files)

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            agent.firstRunHasRules = path == "AGENTS.md"
            agent.expectedGeneratedFile = path to content
            reopened.dispatch(SkillAction.Start)
            assertNull(reopened.state.value.failure)
            val run = assertNotNull(reopened.state.value.run)
            assertEquals(1, run.completed)
            assertEquals(saved.files, run.inputs.selected.single().files)
            assertEquals(1, agent.workers)
            assertFalse(Files.exists(project.resolve(path)))
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertNull(dao.guardFor(project.toString()))
        }

    @Test
    fun assistantAddsAFifthHypothesisWithoutChangingTheFourCardGenerationLimit() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            agent.draftReply = """
                {"kind":"Proposal","message":"Добавлю отдельную гипотезу","changes":{
                  "hypotheses":[{"name":"Пятая","prompt":"Сохрани все действия в исходном порядке"}]
                }}
            """.trimIndent()
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Создай новую гипотезу"))
            val review = wizard.proposal()
            val addition = review.changes.single()
            assertTrue(addition.id.startsWith("hypotheses/"))
            assertEquals(initial, wizard.state.value.current)
            assertEquals(initial, dao.list().single())
            wizard.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(wizard.state.value.assistant.error)
            assertNull(wizard.state.value.assistant.proposal)
            val saved = assertNotNull(wizard.state.value.current)
            assertOnlyOneAdded(initial, saved)
            assertEquals("hypotheses/" + saved.hypotheses.last().id, addition.id)
            assertEquals("Пятая", saved.hypotheses.last().name)
            assertEquals("Сохрани все действия в исходном порядке", saved.hypotheses.last().prompt)
            assertEquals(saved, dao.list().single())

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertNull(reopened.state.value.assistant.proposal)
            val loaded = assertNotNull(reopened.state.value.current)
            assertEquals(saved, loaded)
            assertFalse(loaded.inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)
            assertEquals(0, agent.workers)
        }

    @Test
    fun generateAppendsAtTheBatchLimitAndRegenerateReplacesWithoutIncreasingIt() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            wizard.dispatch(SkillAction.Generate())
            assertNull(wizard.state.value.failure)
            val appended = assertNotNull(wizard.state.value.current)
            assertOnlyOneAdded(initial, appended)
            assertEquals(2, agent.generations)
            assertEquals(appended, dao.list().single())

            agent.generationBatch = fourCardBatch()
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val regenerated = assertNotNull(wizard.state.value.current)
            assertEquals(3, agent.generations)
            assertEquals(4, regenerated.limit)
            assertEquals(4, regenerated.hypotheses.size)
            val previousIds = appended.hypotheses.map { it.id }.toSet()
            assertTrue(regenerated.hypotheses.none { it.id in previousIds })
            assertFalse(regenerated.inputsChangedSinceGeneration)
            assertEquals(regenerated, dao.list().single())
        }

    @Test
    fun assistantSpecialistAppendsAtTheBatchLimitOnlyAfterApproval() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            var step = 0
            agent.assistantScript = {
                if (step++ == 0) """{"kind":"GenerateHypotheses","message":"Дополню список","append":true}"""
                else """{"kind":"Proposal","message":"Предлагаю ещё один вариант"}"""
            }
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Сгенерируй ещё вариант и добавь к текущим"))
            val review = wizard.proposal()
            assertTrue(review.changes.single().id.startsWith("hypotheses/"))
            assertEquals(2, agent.generations)
            assertEquals(initial, dao.list().single())
            assertEquals(initial, wizard.state.value.current)
            wizard.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(wizard.state.value.assistant.error)
            assertOnlyOneAdded(initial, dao.list().single())
            assertEquals(2, agent.generations)
        }

    @Test
    fun editingAnOlderSavedProposalCanRemoveTheLimitIncreaseAndKeepTheFifthCard() =
        withAssistant { connection, dao, agent, _ ->
            val initial = store(connection, dao, agent).generateFourCards(agent)
            val base = initial.forSnapshot()
            val extra = Hypothesis("Пятая", "Сохрани порядок", generatedByAgent = true)
            val reply = WizardReply(
                WizardKind.Proposal, "Добавлю пятую гипотезу",
                base.copy(limit = 5, hypotheses = base.hypotheses + extra),
            )
            // Restore an already persisted review from before the batch-limit fix, bypassing new reply parsing.
            val review = AssistantDiff.review(base, reply, setOf(), null)
            val pending = AssistantPlan(review, base, reply, 0, null, null, setOf(), null)
            val history = listOf(
                AssistantMessage(text = "Создай новую гипотезу", user = true),
                AssistantMessage(text = reply.message),
            )
            dao.saveAssistant(base.id, Json.encodeToString(AssistantThread(history, pending)))
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.proposal()
            assertTrue(loaded.changes.any { it.id == "limit" })
            reopened.dispatch(SkillAction.Assistant.Edit(loaded.id, mapOf(), setOf("limit")))
            val edited = reopened.proposal()
            assertEquals("hypotheses/" + extra.id, edited.changes.single().id)
            assertEquals(initial, dao.list().single())
            reopened.dispatch(SkillAction.Assistant.Approve(edited.id))
            assertNull(reopened.state.value.assistant.error)
            val saved = dao.list().single()
            assertOnlyOneAdded(initial, saved)
            assertEquals(extra, saved.hypotheses.last())
            assertEquals(1, agent.generations)
        }

    private fun fourCardBatch(): String = (1..4).joinToString(prefix = "[", postfix = "]") { number ->
        """{"name":"Вариант $number","prompt":"Проверь действие $number","files":{}}"""
    }

    private suspend fun SkillStore.generateFourCards(agent: RecordedAgent): Experiment {
        dispatch(SkillAction.Load)
        val initial = assertNotNull(state.value.current)
        dispatch(SkillAction.Edit(initial.copy(limit = 4, hypotheses = listOf(), throughHypothesesEnabled = false)))
        agent.generationBatch = fourCardBatch()
        dispatch(SkillAction.Generate())
        agent.generationBatch = null
        assertNull(state.value.failure)
        val generated = assertNotNull(state.value.current)
        assertEquals(4, generated.limit)
        assertEquals(4, generated.hypotheses.size)
        assertTrue(generated.hypotheses.all { it.generatedByAgent })
        assertNotNull(generated.generationInputs)
        assertFalse(generated.inputsChangedSinceGeneration)
        return generated
    }

    private fun assertOnlyOneAdded(initial: Experiment, saved: Experiment) {
        assertEquals(4, saved.limit)
        assertEquals(5, saved.hypotheses.size)
        val extra = saved.hypotheses.last()
        assertTrue(extra.generatedByAgent)
        assertTrue(initial.hypotheses.none { it.id == extra.id })
        assertEquals(initial.copy(revision = initial.revision + 1, hypotheses = initial.hypotheses + extra), saved)
        assertFalse(saved.inputsChangedSinceGeneration)
    }

    @Test
    fun assistantExpectedPngKeepsGeneratedCardsStaleUntilOneExplicitRegeneration() =
        withAssistant { connection, dao, agent, project ->
            val initial = store(connection, dao, agent)
            val generated = initial.generateOneCard()
            val marker = assertNotNull(generated.generationInputs)
            assertEquals(1, agent.generations)
            val image = expectedImage(project)
            agent.draftReply = """
                {"kind":"Proposal","message":"Уточню результат по снимку","changes":{
                  "expected":"Следовать образцу","attachments":{"expected":["${image.id}"]}
                }}
            """.trimIndent()
            initial.dispatch(SkillAction.Assistant.Send(generated.id, "Уточни результат по образцу", listOf(image)))
            val review = initial.proposal()
            assertTrue(review.changes.any { it.id == "expected" })
            assertTrue(review.changes.any { it.id == "expectedDetails" })
            assertEquals(generated, dao.list().single())
            initial.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(initial.state.value.assistant.error)
            val changed = assertNotNull(initial.state.value.current)
            assertEquals("Следовать образцу", changed.expected)
            assertEquals(listOf(image), changed.expectedDetails.files)
            assertEquals(generated.hypotheses, changed.hypotheses)
            assertEquals(marker, changed.generationInputs)
            assertTrue(changed.inputsChangedSinceGeneration)

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertEquals(changed, reopened.state.value.current)
            agent.draftReply = """{"kind":"Proposal","message":"Переименую","changes":{"name":"Проверка по PNG"}}"""
            reopened.dispatch(SkillAction.Assistant.Send(generated.id, "Переименуй эксперимент"))
            reopened.dispatch(SkillAction.Assistant.Approve(reopened.proposal().id))
            assertNull(reopened.state.value.assistant.error)
            val renamed = assertNotNull(reopened.state.value.current)
            assertEquals("Проверка по PNG", renamed.name)
            assertEquals(marker, renamed.generationInputs)
            assertEquals(generated.hypotheses, renamed.hypotheses)
            assertTrue(renamed.inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)

            reopened.dispatch(SkillAction.Regenerate)
            assertNull(reopened.state.value.failure)
            val replaced = assertNotNull(reopened.state.value.current)
            assertEquals(2, agent.generations)
            assertEquals(listOf(image), agent.lastGenerationFiles)
            assertTrue(replaced.hypotheses.single().id != generated.hypotheses.single().id)
            assertFalse(replaced.inputsChangedSinceGeneration)
            val afterRestart = store(connection, dao, agent)
            afterRestart.dispatch(SkillAction.Load)
            assertEquals(replaced, afterRestart.state.value.current)
            assertEquals(2, agent.generations)
        }

    @Test
    fun assistantAttachmentOnlyChangeUsesPreviousInputsWhenLegacyMarkerIsAbsent() =
        withAssistant { connection, dao, agent, project ->
            val generated = store(connection, dao, agent).generateOneCard()
            val legacy = generated.copy(revision = generated.revision + 1, generationInputs = null)
            dao.save(legacy)
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertEquals(legacy, reopened.state.value.current)
            assertFalse(legacy.inputsChangedSinceGeneration)
            val image = expectedImage(project)
            agent.draftReply = """
                {"kind":"Proposal","message":"Добавлю снимок","changes":{"attachments":{"expected":["${image.id}"]}}}
            """.trimIndent()
            reopened.dispatch(SkillAction.Assistant.Send(legacy.id, "Прикрепи снимок к результату", listOf(image)))
            reopened.dispatch(SkillAction.Assistant.Approve(reopened.proposal().id))
            assertNull(reopened.state.value.assistant.error)
            val changed = dao.list().single()
            assertEquals(legacy.expected, changed.expected)
            assertEquals(listOf(image), changed.expectedDetails.files)
            assertEquals(legacy.hypotheses, changed.hypotheses)
            assertTrue(changed.inputsChangedSinceGeneration)
            assertFalse(changed.copy(expectedDetails = legacy.expectedDetails).inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)
        }

    @Test
    fun assistantGenerationMatchesTheReviewedInputsAfterRestart() = assistantGeneratedProposal(edit = false)

    @Test
    fun editingExpectedAfterAssistantGenerationInvalidatesOnlyTheGeneratedInputs() =
        assistantGeneratedProposal(edit = true)

    @Test
    fun excludingAllProposedCardsKeepsTheInputsOfTheOriginalHypotheses() =
        withAssistant { connection, dao, agent, _ ->
            val initial = store(connection, dao, agent)
            val original = initial.generateOneCard()
            val oldId = original.hypotheses.single().id
            agent.draftReply = """
                {"kind":"Proposal","message":"Заменю гипотезу","changes":{
                  "expected":"Сравнить заголовки",
                  "hypotheses":[{"id":"$oldId","remove":true},{"name":"Заголовки","prompt":"Сверь заголовки"}]
                }}
            """.trimIndent()
            initial.dispatch(SkillAction.Assistant.Send(original.id, "Предложи замену гипотезы и измени цель"))
            val review = initial.proposal()
            val rows = review.changes.map { it.id }.filter { it.startsWith("hypotheses/") }.toSet()
            assertEquals(2, rows.size)
            initial.dispatch(SkillAction.Assistant.Edit(review.id, mapOf(), rows))
            initial.dispatch(SkillAction.Assistant.Approve(initial.proposal().id))
            assertNull(initial.state.value.assistant.error)
            val changed = dao.list().single()
            assertEquals("Сравнить заголовки", changed.expected)
            assertEquals(original.hypotheses, changed.hypotheses)
            assertEquals(original.generationInputs, changed.generationInputs)
            assertTrue(changed.inputsChangedSinceGeneration)
        }

    private fun assistantGeneratedProposal(edit: Boolean) = withAssistant { connection, dao, agent, _ ->
        val initial = store(connection, dao, agent)
        val first = initial.generateOneCard()
        val target = "Сохранить порядок элементов"
        var step = 0
        agent.assistantScript = {
            if (step++ == 0) {
                """{"kind":"GenerateHypotheses","message":"Сформирую заново","changes":{"expected":"$target"}}"""
            } else """{"kind":"Proposal","message":"Новые гипотезы готовы"}"""
        }
        initial.dispatch(SkillAction.Assistant.Send(first.id, "Уточни результат и создай новые гипотезы"))
        val proposed = initial.proposal()
        assertEquals(2, agent.generations)
        assertEquals(first, dao.list().single())
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(proposed.id, reopened.proposal().id)
        val approved = if (edit) "Сохранить ещё и заголовки" else target
        if (edit) {
            reopened.dispatch(SkillAction.Assistant.Edit(proposed.id, mapOf("expected" to approved), setOf()))
        }
        val review = reopened.proposal()
        assertEquals(approved, review.changes.single { it.id == "expected" }.after)
        reopened.dispatch(SkillAction.Assistant.Approve(review.id))
        assertNull(reopened.state.value.assistant.error)
        val saved = assertNotNull(reopened.state.value.current)
        assertEquals(approved, saved.expected)
        assertTrue(saved.hypotheses.single().id != first.hypotheses.single().id)
        assertNotNull(saved.generationInputs)
        assertEquals(edit, saved.inputsChangedSinceGeneration)
        assertFalse(saved.copy(expected = target).inputsChangedSinceGeneration)
        val restarted = store(connection, dao, agent)
        restarted.dispatch(SkillAction.Load)
        assertEquals(saved, restarted.state.value.current)
        assertEquals(2, agent.generations)
    }

    private suspend fun SkillStore.generateOneCard(): Experiment {
        dispatch(SkillAction.Load)
        val initial = assertNotNull(state.value.current)
        dispatch(SkillAction.Edit(initial.copy(hypotheses = listOf(), throughHypothesesEnabled = false, limit = 1)))
        dispatch(SkillAction.Generate())
        assertNull(state.value.failure)
        val generated = assertNotNull(state.value.current)
        assertTrue(generated.hypotheses.single().generatedByAgent)
        assertNotNull(generated.generationInputs)
        assertFalse(generated.inputsChangedSinceGeneration)
        return generated
    }

    private fun expectedImage(project: Path): PromptAttachment {
        val data = Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        )
        val image = PromptAttachment(
            name = "expected.png", mimeType = "image/png", sizeBytes = data.size.toLong(),
            managedPath = "skill-builder/assistant/expected/attachment.png",
        )
        val path = project.parent.resolve("attachments").resolve(image.managedPath)
        Files.createDirectories(path.parent)
        Files.write(path, data)
        return image
    }

    @Test
    fun assistantEditAndRejectionDoNotRunAnythingAndApprovalExecutesOnlyTheReviewedDiff() =
        withAssistant { connection, dao, agent, project ->
            val initial = store(connection, dao, agent)
            initial.dispatch(SkillAction.Load)
            initial.dispatch(SkillAction.Assistant.Toggle)
            assertTrue(initial.state.value.assistantOpen)
            val input = assertNotNull(initial.state.value.current)
            agent.draftReply = """
                {"kind":"Proposal","message":"Изменю цель","changes":{"expected":"Уточнение"},"run":"Start"}
            """.trimIndent()
            initial.dispatch(SkillAction.Assistant.Send(input.id, "Уточни цель и проверь"))
            val first = initial.proposal()
            assertEquals("Уточнение", first.changes.single { it.id == "expected" }.after)
            assertTrue(first.changes.single { it.id == "run" }.action)
            initial.dispatch(SkillAction.Assistant.Edit(first.id, mapOf("expected" to "Не сохранять"), setOf("run")))
            val edited = initial.proposal()
            assertEquals("Не сохранять", edited.changes.single().after)
            assertTrue(edited.id != first.id)
            initial.dispatch(SkillAction.Assistant.Approve(first.id))
            assertEquals(edited, initial.proposal())
            initial.dispatch(SkillAction.Assistant.Reject(edited.id))
            assertNull(initial.state.value.assistant.proposal)
            assertTrue(initial.state.value.assistant.messages.any { it.rejected })
            assertEquals(input, dao.list().single())
            assertNull(dao.currentRun(input.id))
            assertEquals(0, agent.workers)

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertNull(reopened.state.value.assistant.proposal)
            reopened.dispatch(SkillAction.Assistant.Send(input.id, "Проверь новый вариант"))
            assertFalse("Не сохранять" in agent.lastDraftPrompt)
            val next = reopened.proposal()
            reopened.dispatch(SkillAction.Assistant.Edit(next.id, mapOf("expected" to "Итоговая цель"), emptySet()))
            val review = reopened.proposal()
            assertEquals(input, dao.list().single())
            assertEquals(0, agent.workers)
            reopened.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(reopened.state.value.assistant.error)
            assertNull(reopened.state.value.assistant.proposal)
            assertEquals("Итоговая цель", reopened.state.value.current?.expected)
            assertEquals("Итоговая цель", dao.currentRun(input.id)?.inputs?.expected)
            assertEquals(Gate.Failed, reopened.state.value.run?.results?.single()?.gate)
            reopened.dispatch(SkillAction.Assistant.Approve(review.id))
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            assertNull(dao.guardFor(project.toString()))
        }

    @Test
    fun assistantRejectDropsTheTrialAndCannotBeReplayed() =
        withAssistant { connection, dao, agent, project ->
            val initial = store(connection, dao, agent)
            initial.dispatch(SkillAction.Load)
            val input = assertNotNull(initial.state.value.current)
            agent.assistantScript = {
                if (agent.workers == 0) """{"kind":"Trial","message":"Пробная серия"}"""
                else """{"kind":"Proposal","message":"Готово","run":"Publish"}"""
            }
            initial.dispatch(SkillAction.Assistant.Send(input.id, "Сделай один пробный прогон"))
            val proposal = initial.proposal()
            assertNotNull(dao.trial(agent.lastSnapshot))
            assertNull(dao.currentRun(input.id))
            initial.dispatch(SkillAction.Assistant.Reject(proposal.id))
            assertNull(initial.state.value.assistant.error)
            assertNull(dao.snapshot(agent.lastSnapshot))
            val afterRestart = store(connection, dao, agent)
            afterRestart.dispatch(SkillAction.Load)
            afterRestart.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(afterRestart.state.value.assistant.proposal)
            assertNull(afterRestart.state.value.run)
            assertEquals(input, dao.list().single())
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        }

    @Test
    fun assistantTrialPublishesTheSameReportAndFilesOnceAcrossRestarts() =
        withAssistant(installRules = true) { connection, dao, agent, project ->
            val input = dao.list().single()
            val previous = ExecutionSnapshot(input, "original", rubric = input.rubric)
            val saved = ExecutionResult("old", input.selected.single().id, 1, response = "старый отчёт")
            dao.begin(previous, project.toString(), "old-journal")
            dao.start(previous.id, saved)
            dao.record(saved)
            dao.verified(saved.id)
            dao.release(previous.id)
            agent.assistantScript = {
                if (agent.workers == 0) {
                    """{"kind":"Trial","message":"Проверяю","changes":{"expected":"Проверенная цель"}}"""
                } else {
                    """{"kind":"Proposal","message":"Готово","run":"Publish","applyResult":"${agent.lastExecution}"}"""
                }
            }
            val initial = store(connection, dao, agent)
            initial.dispatch(SkillAction.Load)
            initial.dispatch(SkillAction.Assistant.Send(input.id, "Проверь и предложи установить правила"))
            val review = initial.proposal()
            assertEquals(setOf("expected", "run", "apply"), review.changes.map { it.id }.toSet())
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertEquals(input, dao.list().single())
            assertEquals(previous.id, initial.state.value.run?.id)
            assertEquals("старый отчёт", dao.currentRun(input.id)?.results?.single()?.response)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            val pending = assertNotNull(dao.readAssistant(input.id))

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertEquals(review, reopened.proposal())
            reopened.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(reopened.state.value.assistant.error)
            assertNull(reopened.state.value.assistant.proposal)
            val published = assertNotNull(dao.currentRun(input.id))
            assertEquals("Проверенная цель", dao.list().single().expected)
            assertEquals(agent.lastExecution, published.results.single().id)
            assertEquals(listOf(agent.lastExecution), published.appliedResults)
            assertEquals("Keep useful actions.", Files.readString(project.resolve("AGENTS.md")))
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            assertNull(dao.guardFor(project.toString()))

            // Recreate a stop between committing the receipt and marking the chat proposal as accepted.
            dao.saveAssistant(input.id, pending)
            val restarted = store(connection, dao, agent)
            restarted.dispatch(SkillAction.Load)
            assertNull(restarted.state.value.assistant.proposal)
            restarted.dispatch(SkillAction.Assistant.Approve(review.id))
            assertEquals(published, dao.currentRun(input.id))
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
        }

    @Test
    fun assistantReadKeepsTheOriginalReportAfterApprovedRerunAndRestart() =
        withAssistant { connection, dao, agent, _ ->
            val previousAgent = RecordedAgent(dao, rewrite = false)
            previousAgent.report = "## Старая проверка\\n\\n**Архивный вывод** для первого запуска."
            val previous = store(connection, dao, previousAgent)
            previous.dispatch(SkillAction.Load)
            val initial = assertNotNull(previous.state.value.current)
            previous.dispatch(SkillAction.Edit(initial.copy(conflictPolicy = ConflictPolicy.ContinueAndRestore)))
            previous.dispatch(SkillAction.RunExperiment)
            val old = assertNotNull(previous.state.value.run, previous.state.value.failure.toString())
            val row = old.results.single()
            assertTrue("Архивный вывод" in row.reportMarkdown)
            assertTrue(row.evidence.isNotEmpty())
            assertNotNull(row.quality)

            val active = store(connection, dao, agent)
            active.dispatch(SkillAction.Load)
            var calls = 0
            agent.assistantScript = {
                if (calls++ == 0) """{"kind":"Read","message":"Открываю отчёт","target":"${row.id}"}"""
                else """{"kind":"Proposal","message":"Предлагаю повторить проверку","run":"Start"}"""
            }
            active.dispatch(SkillAction.Assistant.Send(initial.id, "Прочитай прошлый отчёт и повтори проверку"))
            val proposal = active.proposal()
            assertEquals(2, calls)
            assertEquals(0, agent.workers)
            val message = active.state.value.assistant.messages.single { row.id in it.reportIds }
            assertFalse(message.user)
            active.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(active.state.value.assistant.error)
            assertEquals(1, agent.workers)
            assertNull(dao.snapshot(old.id))
            val current = assertNotNull(dao.currentRun(initial.id))
            assertTrue(current.results.single().id != row.id)
            assertFalse("Архивный вывод" in current.results.single().reportMarkdown)
            assertEquals(row.reportMarkdown, active.state.value.assistant.reports[row.id]?.markdown)

            val reloaded = store(connection, dao, agent)
            reloaded.dispatch(SkillAction.Load)
            val chat = reloaded.state.value.assistant
            assertEquals(listOf(row.id), chat.messages.single { it.id == message.id }.reportIds)
            assertEquals(row.id, chat.messages.single { it.id == message.id }.reportId)
            val archive = assertNotNull(chat.reports[row.id])
            val activeResult = current.results.single()
            assertEquals(activeResult.id, chat.messages.last().reportId)
            assertEquals(activeResult.reportMarkdown, chat.reports[activeResult.id]?.markdown)
            assertEquals(row.id, archive.executionId)
            assertEquals(row.reportMarkdown, archive.markdown)
            assertEquals(old.inputs.selected.single().name, archive.label)
            assertEquals(row.number, archive.number)
            assertEquals(old.criteria, archive.criteria)
            assertEquals(row.evidence, archive.evidence)
            assertEquals(row.quality, archive.quality)
            assertEquals(current.id, reloaded.state.value.run?.id)
            assertEquals(1, agent.workers)
        }

    @Test
    fun assistantArchivesMultipleReadTargetsOnlyForTheirOwningExperiment() =
        withAssistant { connection, dao, agent, project ->
            val base = dao.list().single()
            val input = base.copy(repeats = 2, revision = base.revision + 1)
            dao.save(input)
            val previous = dao.previousReports(input, project)
            val rows = previous.results
            val owner = store(connection, dao, agent)
            owner.dispatch(SkillAction.Load)
            var step = 0
            agent.assistantScript = {
                when (step++) {
                    0 -> """{"kind":"Read","message":"Второй повтор","target":"${rows[1].id}"}"""
                    1 -> """{"kind":"Read","message":"Первый повтор","target":"${rows[0].id}"}"""
                    2 -> """{"kind":"Read","message":"Перечитываю","target":"${rows[1].id}@0"}"""
                    3 -> """{"kind":"Trial","message":"Один пробный запуск","changes":{"repeats":1}}"""
                    else -> """{"kind":"Proposal","message":"Сравнил оба повтора","run":"Publish"}"""
                }
            }
            owner.dispatch(SkillAction.Assistant.Send(input.id, "Сравни оба отчёта и подготовь один новый прогон"))
            val proposal = owner.proposal()
            assertEquals(previous.id, dao.currentRun(input.id)?.id)
            val targets = listOf(rows[1].id, rows[0].id)
            val linked = owner.state.value.assistant.messages.single { it.reportIds == targets }
            owner.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(owner.state.value.assistant.error)
            assertNull(dao.snapshot(previous.id))
            assertEquals(1, agent.workers)
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val chat = reopened.state.value.assistant
            assertEquals(targets, chat.messages.single { it.id == linked.id }.reportIds)
            for (row in rows) {
                val report = assertNotNull(chat.reports[row.id])
                assertEquals(row.id, report.executionId)
                assertEquals(row.reportMarkdown, report.markdown)
                assertEquals(row.number, report.number)
                assertEquals(row.evidence, report.evidence)
                assertEquals(row.quality, report.quality)
            }
            reopened.dispatch(SkillAction.Create(input.project))
            val other = assertNotNull(reopened.state.value.current)
            assertTrue(input.id != other.id)
            assertTrue(reopened.state.value.assistant.reports.isEmpty())
            var asked = false
            agent.assistantScript = {
                if (!asked) {
                    asked = true
                    """{"kind":"Read","message":"Проверяю доступ","target":"${rows.first().id}"}"""
                } else """{"kind":"Answer","message":"Отчёт недоступен"}"""
            }
            reopened.dispatch(SkillAction.Assistant.Send(other.id, "Проверь доступ к отчёту"))
            assertNull(reopened.state.value.assistant.error)
            assertFalse("Частный вывод" in agent.lastDraftPrompt)
            assertTrue(reopened.state.value.assistant.reports.isEmpty())
            assertTrue(reopened.state.value.assistant.messages.all { it.reportIds.isEmpty() && it.reportId == null })
            reopened.dispatch(SkillAction.Select(input.id))
            assertEquals(chat.reports, reopened.state.value.assistant.reports)
        }

    private suspend fun ExperimentDao.previousReports(input: Experiment, project: Path): ExecutionSnapshot {
        val previous = ExecutionSnapshot(input, "old", rubric = input.rubric, usesVariantPrompt = true)
        begin(previous, project.toString(), "old-journal")
        for (number in 1..input.repeats) {
            val id = "old-result-$number"
            val row = ExecutionResult(
                id, input.selected.single().id, number, reportMarkdown = "## Частный вывод $number\n\n*Итог*",
                evidence = listOf("Проверено $number"), weightedScore = 25.0 * number,
            )
            start(previous.id, row)
            access {
                bindSession(id, input.id, previous.id, id, "Оценка")
                sessionClosed(id)
                confirmClose(id)
            }
            record(row)
            verified(id)
        }
        release(previous.id)
        return assertNotNull(currentRun(input.id))
    }

    @Test
    fun assistantRejectionAlsoArchivesClarificationAcrossRestarts() =
        withAssistant { connection, dao, agent, _ ->
            val input = dao.list().single()
            val first = store(connection, dao, agent)
            first.dispatch(SkillAction.Load)
            agent.draftReply = """{"kind":"Question","message":"Выбрать расчёт?","options":["Быстрый","Точный"]}"""
            first.dispatch(SkillAction.Assistant.Send(input.id, "Исходная просьба"))
            assertEquals(listOf("Быстрый", "Точный"), first.state.value.assistant.messages.last().options)
            val next = store(connection, dao, agent)
            next.dispatch(SkillAction.Load)
            agent.draftReply = """{"kind":"Proposal","message":"Расчёт","changes":{"expected":"Правка из ветки"}}"""
            next.dispatch(SkillAction.Assistant.Send(input.id, "Точный"))
            next.dispatch(SkillAction.Assistant.Reject(next.proposal().id))
            agent.draftReply = """{"kind":"Answer","message":"Хорошо"}"""
            next.dispatch(SkillAction.Assistant.Send(input.id, "Предложи другой способ"))
            assertTrue("Исходная просьба" in agent.lastDraftPrompt)
            assertFalse("Выбрать расчёт?" in agent.lastDraftPrompt)
            assertFalse("Точный" in agent.lastDraftPrompt)
            assertFalse("Правка из ветки" in agent.lastDraftPrompt)
            assertEquals(input, dao.list().single())
        }

    @Test
    fun assistantSkipsOnlyPromptOnlyVariantsForOneRunAndPreservesMixedInstructions() =
        withAssistant(installRules = true) { connection, dao, agent, project ->
            val input = dao.list().single()
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val only = Hypothesis("Текст", "Изменена задача")
            val mixed = Hypothesis("Смешанная", "Другая задача", files = mapOf("AGENTS.md" to "Keep useful actions."))
            store.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(only, mixed))))
            agent.draftReply = """
                {"kind":"Proposal","message":"Перезапуск","run":"Start","skipPromptOnly":true}
            """.trimIndent()
            store.dispatch(SkillAction.Assistant.Send(input.id, "Запусти без вариантов, меняющих только промпт"))
            val plan = store.proposal()
            assertTrue(plan.changes.single { it.id == "filter" }.after.contains(only.name))
            store.dispatch(SkillAction.Assistant.Approve(plan.id))
            assertNull(store.state.value.assistant.error)
            val saved = dao.list().single()
            val report = assertNotNull(dao.currentRun(input.id))
            assertEquals(listOf(only, mixed), saved.selected)
            assertTrue(report.inputs.sameInputs(saved))
            assertEquals(mixed.id, report.results.single().environment)
            assertEquals(mixed.prompt, report.executionPrompt(report.results.single()).body)
            assertEquals(1, agent.workers)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
        }

    @Test
    fun adviceCannotStartSpecialistsEvenWhenTheModelAsksForATrial() =
        withAssistant { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            var turn = 0
            agent.assistantScript = {
                if (turn++ == 0) {
                    """{"kind":"Trial","message":"Сравню прогоны","changes":{"expected":"Подмена"}}"""
                } else {
                    assertFalse("Подмена" in agent.lastDraftPrompt)
                    """{"kind":"Answer","message":"По описанию сильнее вторая гипотеза."}"""
                }
            }
            wizard.dispatch(SkillAction.Assistant.Send(input.id, "Какая гипотеза может иметь реальный успех?"))
            val chat = wizard.state.value.assistant
            assertNull(chat.error)
            assertEquals("По описанию сильнее вторая гипотеза.", chat.messages.last().text)
            assertEquals(0, agent.workers)
            assertEquals(0, agent.generations)
            assertNull(dao.currentRun(input.id))
            assertNull(dao.guardFor(project.toString()))
            assertEquals(input, dao.list().single())
        }

    @Test
    fun analyticalReadAndAnswerUseEmptyDirectoriesAndDowngradeTheAssistantForEachTurn() =
        analyticalReadAndAnswer(modes = listOf("read-only", "workspace-write"))

    @Test
    fun analyticalReadAndAnswerUseEmptyDirectoriesWithoutAModeSelector() =
        analyticalReadAndAnswer(modes = listOf())

    private fun analyticalReadAndAnswer(modes: List<String>) = withAssistant { connection, dao, agent, project ->
        val base = dao.list().single()
        val profile = EngineProfile("side", "assistant-model", "high", "workspace-write", mapOf("fast" to "true"))
        dao.saveAssistantProfile(base, profile)
        val configured = base.withAssistantProfile(profile)
        val previous = dao.previousReports(configured, project)
        val row = previous.results.single()
        val code = "fun projectOnlyExample() = 2468"
        val privateText = "private-fixture-value"
        Files.writeString(project.resolve("panel.kt"), code)
        Files.writeString(project.resolve(".env"), privateText)
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        assertEquals(previous, wizard.state.value.run)
        assertEquals(profile, wizard.state.value.current?.assistantProfile)
        val directories = mutableListOf<Path>()
        val prompts = mutableListOf<String>()
        agent.assistantModes = modes
        agent.onAssistantPrompt = { input, directory, prompt ->
            val path = Path.of(directory).toRealPath()
            assertFalse(path.startsWith(project))
            assertTrue(Files.list(path).use { it.findAny().isEmpty }, "Unexpected project files in $path")
            directories.add(path)
            prompts.add(prompt.text)
            assertFalse(code in prompt.text)
            assertFalse(privateText in prompt.text)
            assertTrue(prompt.attachedFiles.isEmpty())
            assertEquals(profile.engine, input.engine)
            assertEquals(profile.model, input.model)
            if ("read-only" in modes) {
                assertEquals("read-only", input.executionMode)
                assertFalse(input.writeInProject)
            } else {
                assertTrue(input.executionMode.isBlank() || input.executionMode == "default")
            }
        }
        agent.assistantScript = {
            if (prompts.size == 1) """{"kind":"Read","message":"Открою отчёт","target":"${row.id}"}"""
            else """{"kind":"Answer","message":"В отчёте есть обоснование."}"""
        }
        wizard.dispatch(SkillAction.Assistant.Send(base.id, "В отчёте есть обоснование оценки?"))
        val chat = wizard.state.value.assistant
        assertNull(chat.error)
        assertNull(chat.proposal)
        assertEquals("В отчёте есть обоснование.", chat.messages.last().text)
        assertEquals(listOf("Изучаю отчёт"), chat.messages.last().activity.map { it.title })
        assertEquals(row.reportMarkdown, chat.reports[row.id]?.markdown)
        assertEquals(2, prompts.size)
        assertEquals(2, directories.distinct().size)
        assertTrue(row.evidence.single() in prompts.last())
        assertEquals(previous, wizard.state.value.run)
        assertEquals(previous, dao.currentRun(base.id))
        assertEquals(configured, wizard.state.value.current)
        assertEquals(configured, dao.list().single())
        assertEquals(code, Files.readString(project.resolve("panel.kt")))
        assertEquals(privateText, Files.readString(project.resolve(".env")))
        assertEquals(0, agent.workers + agent.assessments + agent.generations + agent.plans)
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun separateAssistantProfileSurvivesCancelRestartAndNewExperiment() =
        withAssistant { connection, dao, agent, _ ->
            val base = dao.list().single()
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val profile = EngineProfile("side", "assistant-model", "high", "read-only", mapOf("fast" to "true"))
            val configure = SkillAction.Configure(SkillState.Stage.Assistant, profile)
            wizard.dispatch(SkillAction.OpenSettings)
            assertTrue(wizard.state.value.canSaveProfiles)
            assertEquals(base.generationProfile, wizard.state.value.choices.getValue(SkillState.Stage.Assistant).profile)
            wizard.dispatch(configure)
            assertEquals(profile, wizard.state.value.choices.getValue(SkillState.Stage.Assistant).profile)
            wizard.dispatch(SkillAction.CancelSettings)
            assertEquals(base, dao.list().single())
            wizard.dispatch(SkillAction.OpenSettings)
            wizard.dispatch(configure)
            wizard.dispatch(SkillAction.SaveSettings)
            assertNull(wizard.state.value.profileSaveError)
            val saved = base.withAssistantProfile(profile)
            assertEquals(saved, dao.list().single())
            assertEquals(saved, wizard.state.value.current)
            val next = store(connection, dao, agent)
            next.dispatch(SkillAction.Load)
            assertEquals(saved, next.state.value.current)
            agent.draftReply = """{"kind":"Answer","message":"Условия сохранены."}"""
            next.dispatch(SkillAction.Assistant.Send(base.id, "Сверь настройки"))
            assertNull(next.state.value.assistant.error)
            assertEquals(profile, agent.lastAssistantProfile)
            next.dispatch(SkillAction.Create(base.project))
            assertEquals(profile, next.state.value.current?.assistantProfile)
            assertEquals(base.generationProfile, next.state.value.current?.generationProfile)
        }

    @Test
    fun chatProfileChangeInDiffNeedsConfirmationAndDoesNotReplaceTheMainReport() =
        withAssistant { connection, dao, agent, project ->
            val base = dao.list().single()
            val previous = dao.previousReports(base, project)
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            agent.draftReply = """
                {"kind":"Proposal","message":"Предлагаю поменять модель чата.",
                "changes":{"profiles":{"assistant":{"model":"chat-only"}}}}
            """.trimIndent()
            wizard.dispatch(SkillAction.Assistant.Send(base.id, "Поменяй модель чата"))
            val proposal = wizard.proposal()
            assertEquals("Агент эксперимента", proposal.changes.single().title)
            assertEquals(base, dao.list().single())
            wizard.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(wizard.state.value.assistant.error)
            val saved = assertNotNull(wizard.state.value.current)
            assertEquals(base.withAssistantProfile(base.generationProfile.copy(model = "chat-only")), saved)
            assertEquals(previous.id, wizard.state.value.run?.id)
            assertTrue(previous.inputs.sameInputs(saved))
        }

    private fun SkillStore.proposal(): AssistantProposal {
        val chat = state.value.assistant
        assertNull(chat.error)
        return assertNotNull(chat.proposal, state.value.failure.toString())
    }

    private fun withAssistant(
        installRules: Boolean = false,
        block: suspend CoroutineScope.(DatabaseConnection, ExperimentDao, RecordedAgent, Path) -> Unit,
    ) = runBlocking {
        val temp = Files.createTempDirectory("assistant-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("assistant.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("panel.kt"), "initial")
            SkillBuilderProjectCatalogImpl(connection, io).open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            agent.firstRunHasRules = installRules
            val setup = store(connection, dao, agent)
            setup.dispatch(SkillAction.Load)
            val input = assertNotNull(setup.state.value.current)
            val files = if (installRules) mapOf("AGENTS.md" to "Keep useful actions.") else emptyMap()
            val criterion = Criterion(title = "one", levels = listOf("bad", "partial", "good"), gate = 3)
            setup.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", skipBaseline = true,
                hypotheses = listOf(Hypothesis("A", original, files = files)),
                rubric = Rubric(listOf(criterion)), conflictPolicy = ConflictPolicy.ContinueAndKeep,
            )))
            assertNull(setup.state.value.failure)
            block(connection, dao, agent, project)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private fun CoroutineScope.store(
        connection: DatabaseConnection,
        dao: ExperimentDao,
        agent: RecordedAgent,
    ): SkillStore {
        val prefs = Proxy.newProxyInstance(
            PreferencesStore::class.java.classLoader, arrayOf(PreferencesStore::class.java),
        ) { _, method, _ ->
            check(method.name == "observeString")
            flowOf("{}")
        } as PreferencesStore
        val settings = ProjectSettingsDataSourceImpl(io)
        return SkillStoreImpl(
            dao, { _, _, _, _ -> agent }, this, Dispatchers.Default,
            WorkspaceDataSourceImpl(io, settings), settings, SkillBuilderProjectCatalogImpl(connection, io),
            PromptLibrary(prefs, io), AgentWorkLayoutStore(prefs, io),
            CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "") },
            ProjectCheckCatalogImpl(io), TaskCheckDataSourceImpl(io, WorkspaceDataSourceImpl(io, settings)),
        )
    }

    private inner class RecordedAgent(private val dao: ExperimentDao, private val rewrite: Boolean) : AgentDataSource {

        var workers = 0
        val prompts = mutableListOf<String>()
        var assessments = 0
        var lastAssessment = ""
        var report = "OK"
        var plans = 0
        var generations = 0
        var generationBatch: String? = null
        var lastGenerationFiles = listOf<PromptAttachment>()

        override val engines = mapOf("test" to "Local", "side" to "Side")
        var lastAssistantProfile: EngineProfile? = null
        var assistantModes: List<String>? = null

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        var detached = false
        var draftReply = ""
        var assistantScript: (() -> String)? = null
        var onAssistantPrompt: (suspend (Experiment, String, PromptMessage) -> Unit)? = null
        var lastExecution = ""
        var lastSnapshot = ""
        var firstRunHasRules = false
        var expectedGeneratedFile: Pair<String, String>? = null
        var preparationReply = """{"paths":[]}"""
        var lastDraftPrompt = ""

        override suspend fun verifyRelease(snapshot: String) {
            check(!detached) { "Статус предыдущей сессии неизвестен. Завершите работу агента и разблокируйте папку." }
        }

        override suspend fun verifyRecovery(snapshot: String) {
            detached = false
        }

        override suspend fun discover(input: Experiment, folder: String): AgentDataSource.Settings {
            if (input.engine != "side") return AgentDataSource.Settings(SessionSettings(), false)
            fun selector(id: String, value: String) =
                SessionSettings.Selector(id, value, listOf(SessionSettings.Choice(value, value)))
            val modes = assistantModes
            val mode = when {
                modes == null -> selector("mode", input.executionMode)
                modes.isEmpty() -> null
                else -> SessionSettings.Selector(
                    "mode", input.executionMode.takeIf { it in modes } ?: modes.first(),
                    modes.map { SessionSettings.Choice(it, it) },
                )
            }
            val settings = SessionSettings(
                model = selector("model", input.model),
                reasoning = selector("effort", input.effort),
                securityMode = mode,
                options = listOf(SessionSettings.Option("fast", "Fast", null, null, SessionSettings.Value.Toggle(true))),
            )
            return AgentDataSource.Settings(settings, false)
        }

        override suspend fun checkDelivery(experiment: String) = AgentDataSource.Delivery.NoOutstandingAnswer

        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) =
            error("Unexpected question")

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
            if (execution != null) {
                val key = UUID.randomUUID().toString()
                dao.access {
                    bindSession(key, input.id, snapshot, execution, phase)
                    sessionClosed(key)
                    confirmClose(key)
                }
            }
            return when (phase) {
                DraftPhase, AssistantPhase -> {
                    if (phase == AssistantPhase) {
                        lastAssistantProfile = input.executionProfile
                        onAssistantPrompt?.invoke(input, directory, prompt)
                    }
                    lastDraftPrompt = prompt.text
                    Reply(assistantScript?.invoke() ?: draftReply)
                }
                "Гипотезы" -> {
                    generations++
                    lastGenerationFiles = prompt.attachedFiles
                    generationBatch?.let { return Reply(it) }
                    if (rewrite) Reply("""[{"name":"A","prompt":"Версия 1","files":{}}]""")
                    else Reply("""[{"name":"A","prompt":"$original","files":{"AGENTS.md":"Keep useful actions."}}]""")
                }
                "Доработка гипотезы" -> {
                    assertTrue("Версия 1" in prompt.text)
                    Reply("""[{"name":"A","prompt":"Версия 2","files":{"AGENTS.md":"Keep useful actions."}}]""")
                }
                "Критерии" -> {
                    assertTrue(example in prompt.text)
                    plans++
                    Reply("""{"criteria":[{"title":"one","levels":["bad","partial","good"],"gate":3}],
                        "checks":[{"title":"one","path":"panel.kt","text":"message","count":1},
                        {"title":"keep","path":"panel.kt","text":"action","count":1,"counterexample":true}]}""")
                }
                PreparationPhase -> {
                    assertTrue("<existing_exclusions>" in prompt.text)
                    Reply(preparationReply)
                }
                "Исполнение" -> {
                    prompts += prompt.text
                    lastExecution = execution.orEmpty()
                    lastSnapshot = snapshot.orEmpty()
                    workers++
                    val path = Path.of(directory)
                    val configured = Files.exists(path.resolve("AGENTS.md"))
                    assertEquals(firstRunHasRules || workers > (if (rewrite) 2 else 1), configured)
                    expectedGeneratedFile?.let { (file, text) ->
                        assertEquals(text, Files.readString(path.resolve(file)))
                    }
                    val value = if (configured) "message action" else "message message"
                    Files.writeString(path.resolve("panel.kt"), value)
                    onEdited(setOf("panel.kt"))
                    val answer = if (rewrite && workers == 2) {
                        assertTrue(checkNotNull(hasExecutionChanges).invoke())
                        ""
                    } else "finished"
                    Reply(answer, charge = ExecutionResult.Charge(0.05, "USD"))
                }
                "Оценка" -> {
                    assessments++
                    lastAssessment = prompt.text
                    check(assessments != 2) { "Disconnected" }
                    assertFalse("Keep useful actions" in prompt.text)
                    assertFalse("Версия 1" in prompt.text)
                    assertFalse("Версия 2" in prompt.text)
                    val root = Path.of(directory)
                    if (Files.exists(root.resolve("package.json"))) {
                        assertFalse(input.writeInProject)
                        assertTrue(isolatedReview)
                        assertTrue(Files.exists(root.resolve("panel.kt")))
                    }
                    val level = if ("message message" in prompt.text) 2 else 3
                    Reply(
                        """{"rows":[{"id":1,"level":$level,"evidence":"checked"}],"regressions":[],"reportMarkdown":"$report"}""",
                        charge = ExecutionResult.Charge(0.01, "USD"),
                    )
                }
                else -> error("Unexpected phase $phase")
            }
        }
    }
}

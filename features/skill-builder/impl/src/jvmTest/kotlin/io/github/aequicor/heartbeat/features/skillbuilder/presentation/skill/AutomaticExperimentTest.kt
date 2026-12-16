package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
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
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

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
            if (!through) {
                store.dispatch(SkillAction.Navigate(SkillState.Step.Criteria))
                assertEquals(0, agent.plans)
                store.dispatch(SkillAction.GenerateCriteria())
                assertEquals(SkillState.Step.Criteria, store.state.value.step)
                assertEquals(1, agent.plans)
                assertEquals(0, agent.workers)
                store.dispatch(SkillAction.Navigate(SkillState.Step.Queue))
                store.dispatch(SkillAction.Start)
            } else {
                store.dispatch(SkillAction.RunExperiment)
            }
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
            assertEquals(2, report.inputs.taskChecks.size)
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
    fun assessmentOnlyRecoversAPreviousEmptyReplyAfterRestart() = recoverEmptyReply(keepJournal = false)

    @Test
    fun assessmentOnlyAlsoWorksWithTheInterruptedTrialStillInstalled() = recoverEmptyReply(keepJournal = true)

    @Test
    fun editReceiptsSurviveACrashBeforeThePatchWasRecorded() =
        recoverEmptyReply(keepJournal = true, crashBeforeRecord = true)

    private fun recoverEmptyReply(keepJournal: Boolean, crashBeforeRecord: Boolean = false) = runBlocking {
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
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.state.value
            if (keepJournal) assertTrue(loaded.canResumeGuardedEvaluation, loaded.failure.toString())
            else assertEquals(SkillAction.ResumeEvaluation, loaded.continuation?.action)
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

    private fun CoroutineScope.store(
        connection: DatabaseConnection,
        dao: ExperimentDao,
        agent: RecordedAgent,
    ): SkillStore {
        val prefs = Proxy.newProxyInstance(
            PreferencesStore::class.java.classLoader, arrayOf(PreferencesStore::class.java),
        ) { _, method, _ ->
            check(method.name == "observeString")
            flowOf("")
        } as PreferencesStore
        val settings = ProjectSettingsDataSourceImpl(io)
        return SkillStoreImpl(
            dao, { _, _, _, _ -> agent }, this, Dispatchers.Default,
            WorkspaceDataSourceImpl(io, settings), settings, SkillBuilderProjectCatalogImpl(connection, io),
            PromptLibrary(prefs, io), CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "") },
            ProjectCheckCatalogImpl(io), TaskCheckDataSourceImpl(io, WorkspaceDataSourceImpl(io, settings)),
        )
    }

    private inner class RecordedAgent(private val dao: ExperimentDao, private val rewrite: Boolean) : AgentDataSource {

        var workers = 0
        val prompts = mutableListOf<String>()
        var assessments = 0
        var lastAssessment = ""
        var plans = 0

        override val engines = mapOf("test" to "Local")

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        override suspend fun verifyRelease(snapshot: String) = Unit

        override suspend fun discover(input: Experiment, folder: String) =
            AgentDataSource.Settings(SessionSettings(), false)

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
                "Гипотезы" -> if (rewrite) {
                    Reply("""[{"name":"A","prompt":"Версия 1","files":{}}]""")
                } else {
                    Reply("""[{"name":"A","prompt":"$original","files":{"AGENTS.md":"Keep useful actions."}}]""")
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
                "Исполнение" -> {
                    prompts += prompt.text
                    workers++
                    val path = Path.of(directory)
                    val configured = Files.exists(path.resolve("AGENTS.md"))
                    assertEquals(workers > (if (rewrite) 2 else 1), configured)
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
                    assertTrue("Контрпример" in prompt.text)
                    assertFalse("Keep useful actions" in prompt.text)
                    assertFalse("Версия 1" in prompt.text)
                    assertFalse("Версия 2" in prompt.text)
                    Reply(
                        """{"rows":[{"id":1,"level":3,"evidence":"checked"}],"regressions":[],"reportMarkdown":"OK"}""",
                        charge = ExecutionResult.Charge(0.01, "USD"),
                    )
                }
                else -> error("Unexpected phase $phase")
            }
        }
    }
}

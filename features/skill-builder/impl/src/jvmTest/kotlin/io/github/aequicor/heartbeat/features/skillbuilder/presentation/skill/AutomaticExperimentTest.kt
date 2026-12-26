package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.inputsChangedSinceGeneration
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

internal class AutomaticExperimentTest : ExperimentFixture() {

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
                prompt = original, expected = "Сохрани действие", limit = 1,
                instructions = AgentInstructions(criteria = example),
                hypotheses = listOf(Hypothesis("A", original, files = mapOf())),
                rubric = Rubric(listOf(Criterion(title = "one"))), skipBaseline = true, taskChecks = listOf(),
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
            val variant = Hypothesis("A", original, files = mapOf())
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", limit = 1,
                instructions = AgentInstructions(criteria = example),
                hypotheses = listOf(variant), rubric = Rubric(listOf(Criterion(title = "one"))),
                skipBaseline = true, taskChecks = listOf(),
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
                prompt = original, expected = "Сохрани действие", limit = 1,
                instructions = AgentInstructions(criteria = example),
                hypotheses = listOf(Hypothesis("A", original, files = mapOf())),
                rubric = Rubric(listOf(Criterion(title = "one"))),
                skipBaseline = true, taskChecks = listOf(),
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

            verifyExclusions(store, agent, settings, project)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private suspend fun verifyExclusions(
        store: SkillStore,
        agent: RecordedAgent,
        settings: ProjectSettingsDataSourceImpl,
        project: Path,
    ) {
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
    }

    @Test
    fun quickRunOfOlderVersionResumesAndSavesRefinementAboveLatest() =
        runSeries(rewrite = true, quick = true)

    @Test
    fun retriesMalformedRefinementWithoutRepeatingTheWorkerOrSavingAnExtraVersion() =
        runSeries(rewrite = true, quick = true, malformed = true)

    @Test
    fun truncatesOverrunRefinementToTheFirstProposalWithoutAskingAgain() =
        runSeries(rewrite = true, quick = true, overrun = true)

    @Test
    fun executorQuestionnaireIsDeclinedAutomaticallyWithoutWaitingForTheOperator() =
        runSeries(rewrite = true, quick = true, questionnaire = true)

    private fun runSeries(
        rewrite: Boolean,
        through: Boolean = true,
        quick: Boolean = false,
        malformed: Boolean = false,
        overrun: Boolean = false,
        questionnaire: Boolean = false,
    ) = runBlocking {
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
            agent.malformedRefinement = malformed
            agent.overrunRefinement = overrun
            agent.executionQuestionnaire = questionnaire
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = checkNotNull(store.state.value.current)
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", limit = 1,
                instructions = AgentInstructions(criteria = example),
                throughHypothesesEnabled = through,
                conflictPolicy = ConflictPolicy.ContinueAndRestore,
            )))
            generateAndReviewSetup(store, dao, agent)
            if (quick) {
                val card = dao.list().single().hypotheses.single()
                store.dispatch(SkillAction.Commit(input.id, card.copy(prompt = "Другая версия")))
                store.dispatch(SkillAction.SelectVersion(card.id, 1))
                store.dispatch(SkillAction.RunVersion(card.id, 1))
            } else store.dispatch(SkillAction.RunExperiment)
            val stopped = store.state.value
            assertEquals(1, agent.preparations)
            assertTrue(stopped.canResumeRun, stopped.failure.toString())
            if (questionnaire) verifyQuestionnaireDeclined(stopped, agent)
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
            verifyResumed(resumed, first, rewrite, through, agent, project, dao)
            if (malformed) assertEquals(2, agent.refinements)
            if (overrun) assertEquals(1, agent.refinements)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    /** The executor's questionnaire was published, declined in one ask and cleared from «Запросы». */
    private fun verifyQuestionnaireDeclined(stopped: SkillState, agent: RecordedAgent) {
        assertEquals(1, agent.answered.size)
        val (id, option, values) = agent.answered.single()
        assertEquals("executor-questionnaire", id)
        assertEquals("decline", option)
        assertEquals(mapOf<String, List<String>>(), values)
        assertEquals(2, agent.published?.fields?.size)
        val journal = checkNotNull(stopped.run).results.first().log
        assertTrue(
            "Запрос агента отклонён автоматически: серия идёт без оператора" in journal,
            "journal=$journal",
        )
        assertTrue(stopped.requests.isEmpty())
    }

    private suspend fun generateAndReviewSetup(store: SkillStore, dao: ExperimentDao, agent: RecordedAgent) {
        store.dispatch(SkillAction.Generate())
        assertEquals(1, agent.preparations)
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
    }

    private suspend fun verifyResumed(
        resumed: SkillStore,
        first: ExecutionSnapshot,
        rewrite: Boolean,
        through: Boolean,
        agent: RecordedAgent,
        project: Path,
        dao: ExperimentDao,
    ) {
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
        if (rewrite && through) {
            val stored = dao.list().single()
            val selected = stored.hypotheses.single()
            val expectedVersions = if (report.inputs.quickHypothesisId == null) listOf(2, 1) else listOf(3, 2, 1)
            assertEquals(expectedVersions.first(), selected.version)
            assertEquals(expectedVersions, selected.versionsIn(stored).map { it.version })
            assertEquals(1, selected.parentVersion)
            val context = WizardContext(stored, report, null)
            val history = context.read("history")
            assertTrue("${selected.id}:v1" in history)
            assertTrue("${selected.id}:v${selected.version}" in history)
            report.results.forEach { result ->
                val details = context.read(result.id)
                assertTrue("scores" in details && "report" in details && "evidence" in details)
            }
        }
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
}

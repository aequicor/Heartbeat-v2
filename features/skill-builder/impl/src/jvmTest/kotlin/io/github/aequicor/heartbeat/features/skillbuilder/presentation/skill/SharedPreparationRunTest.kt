package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

internal class SharedPreparationRunTest : ExperimentFixture() {

    private class Started(
        val project: Path,
        val store: SkillStore,
        val agent: RecordedAgent,
        val dao: ExperimentDao,
    )

    @Test
    fun researchRunsOnceBeforeTheSeriesAndIsVisibleWhileItRuns() = withSharedPreparation { started ->
        started.agent.liveDiscover = null
        started.store.dispatch(SkillAction.RunExperiment)

        val after = started.store.state.value
        assertNull(after.failure)
        assertNull(after.seriesPreparation)
        assertEquals(1, started.agent.researches)
        assertEquals(1, started.agent.preparations)
        assertEquals(1, started.agent.workers)
        assertEquals(1, started.agent.assessments)
        assertEquals(
            "## Source\npanel.kt\n<tooling>\nSearch inside src.\n</tooling>", after.run?.preparation?.context,
        )
        assertTrue(after.run?.results?.single()?.restored == true)
        val prompt = started.agent.prompts.single()
        assertTrue("<project-research>\n## Source\npanel.kt\n<tooling>\nSearch inside src.\n</tooling>" +
            "\n</project-research>" in prompt)
        assertTrue(prompt.trimEnd().endsWith("a search over the whole project is slow on a large repository." +
            " Follow the tool guidance given before these notes."))
        // The guidance travels in the instruction: before the notes, and recalled after them.
        assertTrue(prompt.indexOf("Follow it: Search inside src.") < prompt.indexOf("<project-research>"))
        assertEquals("Search inside src.", after.run?.preparation?.tooling)
        // The evaluator reads the same project: it receives the guidance without the notes.
        val evaluation = started.agent.assessmentPrompts.single()
        assertTrue("Tool guidance for this repository" in evaluation)
        assertFalse("<project-research>" in evaluation)
        val live = assertNotNull(started.agent.liveResearch)
        assertEquals("Исследование проекта перед серией", live.busy)
        assertEquals(SkillState.Stage.Preparation, live.runningStage)
        assertNull(live.phase)
        assertTrue(live.log.any { it.startsWith("Общая подготовка серии") })
        assertTrue(SharedPreparation.Instructions in assertNotNull(live.seriesPreparation).prompt)
        // The series has no snapshot yet: its earlier results must not show as the ones being started.
        assertTrue(live.seriesStarting)
        // The flag precedes every asynchronous step of the start, beginning with engine profile discovery.
        val starting = assertNotNull(started.agent.liveDiscover)
        assertTrue(starting.seriesStarting)
        assertNull(starting.seriesPreparation)
    }

    @Test
    fun stopDuringResearchLeavesNoSeriesAndNoProjectLock() = withSharedPreparation { started ->
        started.agent.onResearch = { throw CancellationException("Запуск остановлен.") }

        started.store.dispatch(SkillAction.RunExperiment)

        val stopped = started.store.state.value
        assertNull(stopped.busy)
        assertNull(stopped.seriesPreparation)
        assertFalse(stopped.seriesStarting)
        assertFalse(stopped.blocked)
        assertEquals(0, started.agent.workers)
        assertTrue(stopped.run?.results.isNullOrEmpty())
        assertNull(started.dao.guardFor(started.project.toString()))
    }

    @Test
    fun researchFailureIsReportedBeforeAnyExecution() = withSharedPreparation { started ->
        started.agent.onResearch = { error("Не удалось подключить движок: таймаут") }

        started.store.dispatch(SkillAction.RunExperiment)

        val failed = started.store.state.value
        val failure = assertNotNull(failed.failure)
        assertEquals(ExecutionResult.Failure.Stage.Prepare, failure.stage)
        assertEquals(ExecutionResult.Failure.Kind.Error, failure.kind)
        assertEquals("Не удалось подключить движок: таймаут", failure.message)
        assertNull(failed.seriesPreparation)
        assertFalse(failed.seriesStarting)
        assertNull(failed.busy)
        assertEquals(0, started.agent.workers)
        assertFalse(failed.blocked)
    }

    private fun withSharedPreparation(block: suspend (Started) -> Unit) = runBlocking {
        val temp = Files.createTempDirectory("skill-research-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("research.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("panel.kt"), "initial")
            SkillBuilderProjectCatalogImpl(connection, io).open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            agent.researchReply = "## Source\npanel.kt\n<tooling>\nSearch inside src.\n</tooling>"
            val store = store(connection, dao, agent)
            agent.onResearch = { agent.liveResearch = store.state.value }
            agent.onDiscover = { if (agent.liveDiscover == null) agent.liveDiscover = store.state.value }
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            store.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", limit = 1,
                hypotheses = listOf(Hypothesis("A", original, files = mapOf())),
                rubric = Rubric(listOf(Criterion(title = "one"))),
                skipBaseline = true, taskChecks = listOf(), sharedPreparation = true,
            )))
            assertNull(store.state.value.failure)
            block(Started(project, store, agent, dao))
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }
}

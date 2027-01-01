package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.SharedPreparationInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AutoReviewTest : ExperimentFixture() {

    private val modes = listOf(
        SessionSettings.Choice("read-only", "Read-only"),
        SessionSettings.Choice("workspace-write", "Workspace access"),
        SessionSettings.Choice("agent", "Auto review"),
        SessionSettings.Choice("agent-full-access", "Full access"),
    )

    @Test
    fun preparationAndGenerationUseSeparateDisposableCopies() = withAssistant { connection, dao, agent, project ->
        val initial = dao.list().single()
        val profile = EngineProfile("side", mode = "agent")
        agent.catalog = {
            SessionSettings(securityMode = SessionSettings.Selector("mode", "read-only", modes))
        }
        dao.save(initial.copy(revision = initial.revision + 1, preparation = profile, generation = profile))
        val copies = mutableListOf<Path>()
        fun probe(mode: String, directory: String) {
            assertEquals("agent", mode)
            val root = Path.of(directory)
            assertNotEquals(project, root)
            assertEquals("initial", Files.readString(root.resolve("panel.kt")))
            Files.writeString(root.resolve("panel.kt"), "temporary")
            copies.add(root)
        }
        agent.onPreparation = { input, directory, _ -> probe(input.executionMode, directory) }
        agent.onGeneration = { input, directory, _ -> probe(input.executionMode, directory) }
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        wizard.dispatch(SkillAction.Regenerate)
        assertNull(wizard.state.value.failure)
        assertEquals(2, copies.distinct().size)
        assertTrue(copies.none { Files.exists(it) })
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
    }
    @Test
    fun explicitReadOnlyStaysInPlaceEvenWhenAgentIsAvailable() = withAssistant { connection, dao, agent, project ->
        val input = dao.list().single()
        val profile = EngineProfile("side", mode = "read-only")
        agent.catalog = { SessionSettings(securityMode = SessionSettings.Selector("mode", "agent", modes)) }
        dao.save(input.copy(revision = input.revision + 1, preparation = profile, generation = profile))
        agent.onPreparation = { reader, path, _ ->
            assertEquals("read-only", reader.executionMode)
            assertEquals(project.toString(), path)
        }
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        wizard.dispatch(SkillAction.Regenerate)
        assertNull(wizard.state.value.failure)
        assertEquals(1, agent.preparations)
    }

    @Test
    fun sharedResearchUsesTheCopyAndDiscardsWritesOnFailure() = withAssistant { _, dao, agent, project ->
        val profile = EngineProfile("side", mode = "agent")
        agent.catalog = { SessionSettings(securityMode = SessionSettings.Selector("mode", "read-only", modes)) }
        val input = dao.list().single().copy(preparation = profile, sharedPreparation = true)
        val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io))
        lateinit var copy: Path
        val failed = object : AgentDataSource by agent {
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
            ): AgentDataSource.Reply {
                assertEquals("agent", input.executionMode)
                copy = Path.of(directory)
                check(copy != project)
                Files.writeString(copy.resolve("panel.kt"), "temporary")
                error("Interrupted research")
            }
        }
        val answer = SharedPreparationInteractor(failed, workspace).prepare(input, project.toString())
        assertEquals("Interrupted research", answer.exceptionOrNull()?.message)
        assertFalse(Files.exists(copy))
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
    }
}

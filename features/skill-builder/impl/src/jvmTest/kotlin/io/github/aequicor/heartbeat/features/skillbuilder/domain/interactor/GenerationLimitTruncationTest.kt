package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The real reply of the 2026-12-24 incident (five hypotheses at limit four) stays within the limit:
 * the first proposals in reply order are added in one agent ask and the stage never fails.
 */
class GenerationLimitTruncationTest {

    private val threads = SkillTestDispatchers()

    /** Replays scripted replies in order and records every submitted prompt. */
    private class ScriptedAgent(vararg replies: String) : AgentDataSource {

        val prompts = mutableListOf<PromptMessage>()
        private val next = ArrayDeque(replies.toList())

        override val engines = mapOf<String, String>()

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        override suspend fun verifyRelease(snapshot: String) = Unit

        override suspend fun discover(input: Experiment, folder: String) =
            AgentDataSource.Settings(SessionSettings(), supportsProjectWrite = false)

        override suspend fun checkDelivery(experiment: String) = AgentDataSource.Delivery.Unknown

        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) = Unit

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
            prompts += prompt
            return AgentDataSource.Reply(text = next.removeFirst())
        }
    }

    private fun realOverrunAnswer(): String = requireNotNull(
        javaClass.getResourceAsStream("/skillbuilder/round1-generation-answer.json"),
    ) { "Отсутствует фикстура реального ответа из инцидента 2026-12-24." }.readBytes().decodeToString()

    @Test
    fun theRealOverrunReplyIsTruncatedToTheLimitInOneAsk() = runBlocking {
        val answer = realOverrunAnswer()
        val agent = ScriptedAgent(answer)
        val workspace = WorkspaceDataSourceImpl(threads.io, ProjectSettingsDataSourceImpl(threads.io))
        val interactor = HypothesisInteractor(agent, workspace, ExperimentInteractor())
        val input = Experiment("project", prompt = "Сверь отчёт", limit = 4)

        val result = interactor.generate(input, null, null).getOrThrow()

        assertEquals(4, result.size)
        val expected = Json.parseToJsonElement(answer).jsonArray.take(4)
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }
        assertEquals(expected, result.map { it.name })
        assertEquals(1, agent.prompts.size)
    }

    @Test
    fun anOverrunRefinementKeepsTheFirstProposalWithoutAskingAgain() {
        val draft = Hypothesis("Черновик", "Старый промпт", draft = "Исправь")
        val input = Experiment("project", prompt = "Старый промпт", hypotheses = listOf(draft))
        val reply = """[{"name":"A","description":"Первая правка","files":{"AGENTS.md":"Keep useful actions."}},""" +
            """{"name":"B","description":"Вторая правка","files":{"AGENTS.md":"Second try."}}]"""

        val refined = ExperimentInteractor().proposals(input, reply, draft.id).getOrThrow().single()

        assertEquals(draft.id, refined.id)
        assertEquals("Первая правка", refined.description)
        assertEquals("Keep useful actions.", refined.files["AGENTS.md"])
        assertNull(refined.draft)
    }
}

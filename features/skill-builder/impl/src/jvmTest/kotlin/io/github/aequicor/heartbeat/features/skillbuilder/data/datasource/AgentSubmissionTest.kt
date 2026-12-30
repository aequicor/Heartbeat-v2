package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardSubmission
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal class AgentSubmissionTest : AgentDataSourceFixture() {

    @Test
    fun acceptedToolReplyNeedsNoTextAndCannotBeOverwritten() =
        withAgent(phase = AgentDataSource.AssistantPhase, format = Format.Command) { engine, ask ->
            val submission = WizardSubmission.create(Experiment("project"), listOf(), listOf(), null) {
                error("Answers do not need a diff")
            }
            val run = async(submission) { ask() }
            val event = engine.sent.receive()
            val tool = assertNotNull(engine.sessionTool)
            assertTrue("heartbeat submit" in event.text)
            val answer = """{"kind":"Answer","message":"Проверено."}"""
            val invalid = """{"kind":"Answer","message":"Проверено.","run":"Start"}"""
            assertTrue("run" in assertNotNull(tool.submit(invalid)))
            assertNull(submission.result())
            assertNull(tool.submit(answer))
            assertNull(tool.submit(answer))
            assertNotNull(tool.submit("""{"kind":"Answer","message":"Иной ответ."}"""))
            engine.completeWith(event, listOf())
            assertEquals(answer, run.await().text)
            assertEquals("Проверено.", submission.result()?.message)
            assertEquals(1, engine.prompts.size)
            assertNotNull(tool.submit(answer))
        }

    @Test
    fun plainAnswerDoesNotRequireAToolOrJsonCorrection() {
        for (supported in listOf(true, false)) {
            withAgent(phase = AgentDataSource.AssistantPhase, format = Format.Command) { engine, ask ->
                engine.supportsSessionTools = supported
                val submission = WizardSubmission.create(Experiment("project"), listOf(), listOf(), null) {
                    error("Text cannot create a diff")
                }
                val run = async(submission) { ask() }
                val event = engine.sent.receive()
                val answer = "Гипотезы уже подходят."
                engine.completeWith(event, listOf(part("1", answer.take(8)), part("2", answer.drop(8))))
                assertEquals(answer, run.await().text)
                assertEquals(1, engine.prompts.size)
                assertNull(submission.result())
            }
        }
    }

    @Test
    fun proposalUsesTheSameDraftChecksAndKeepsTheOriginalIntact() {
        val input = Experiment("project")
        val submission = WizardSubmission.create(input, listOf(), listOf(), null) { it.draft != input }
        val properties = Json.parseToJsonElement(submission.tool.inputSchema).jsonObject.getValue("properties")
        val changesSchema = properties.jsonObject.getValue("changes").jsonObject.getValue("properties").jsonObject
        assertTrue("hypotheses" in changesSchema && "run" !in changesSchema && "run" in properties.jsonObject)
        val invalid = """{"kind":"Proposal","message":"test","changes":{"run":"Start"}}"""
        assertNotNull(submission.tool.submit(invalid))
        assertNull(submission.result())
        val changes = """{"expected":"${"x".repeat(29_000)}"}"""
        val valid = """{"kind":"Proposal","message":"test","changes":$changes,"reasons":{"expected":"test"}}"""
        assertNull(submission.tool.submit(valid))
        assertEquals(29_000, submission.result()?.draft?.expected?.length)
        assertTrue(input.expected.isEmpty())
        assertEquals(valid, submission.close())
    }
}

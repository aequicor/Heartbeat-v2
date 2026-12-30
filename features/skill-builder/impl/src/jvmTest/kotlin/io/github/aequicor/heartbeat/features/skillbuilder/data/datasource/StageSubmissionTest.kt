package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.PreparationPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class StageSubmissionTest : AgentDataSourceFixture() {

    @Test
    fun preparationAndCriteriaUseDifferentSchemas() {
        submit(PreparationPhase, Format.Exclusions, "paths", """{"paths":["cache"]}""")
        submit("Критерии", Format.Criteria, "criteria", """{"criteria":[{"title":"A","levels":["a","b","c"]}]}""")
    }

    @Test
    fun generatedAndEditedHypothesesReachTheExistingArrayParser() {
        val array = """[{"name":"A","prompt":"New prompt","files":{"SKILL.md":null}}]"""
        val input = """{"hypotheses":$array}"""
        submit("Гипотезы", Format.Hypotheses, "hypotheses", input, array)
        submit("Доработка", Format.Hypotheses, "hypotheses", input, array)
        submit(DraftPhase, Format.Discussion, "hypotheses", input, array)
        submit(DraftPhase, Format.Discussion, "reply", """{"reply":"Объяснение"}""")
    }

    @Test
    fun transferGradeRegressionFollowUpAndCompilerErrorRemainDistinct() {
        val rows = """{"rows":[{"id":2,"level":null,"evidence":"unknown"}],"regressions":[]}"""
        submit("Оценка переноса", Format.Assessment, "rows", rows)
        submit("Оценка", Format.Assessment, "compilerError", """{"compilation":"failed","compilerError":"oops"}""")
        submit("Оценка", Format.Regressions, "regressions", """{"regressions":[]}""")
    }

    @Test
    fun buildReviewerCanSubmitOneOrSeveralFiles() {
        val edits = """[{"line":1,"replacement":"value"}]"""
        submit("Исправление сборки", Format.Edits, "edits", """{"edits":$edits}""")
        submit("Исправление сборки", Format.Files, "files", """{"files":[{"source":1,"edits":$edits}]}""")
    }

    @Test
    fun submittedAssessmentRetainsGoodRowsAndWaitsForBackgroundWork() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val event = engine.sent.receive()
        val tool = assertNotNull(engine.sessionTool)
        val row = """{"id":1,"level":3,"evidence":"confirmed"}"""
        val bad = """{"rows":[$row,{"id":2,"level":"2","evidence":"partial"}]}"""
        assertTrue("rows[1].level" in assertNotNull(tool.submit(bad)))
        val fixed = """{"rows":[{"id":2,"level":2,"evidence":"partial"}],"regressions":[]}"""
        assertNull(tool.submit(fixed))
        val tests = build("gradlew test")
        engine.completeWith(event, listOf(tests))
        runCurrent()
        assertFalse(run.isCompleted)
        engine.finishBackground(tests)
        val result = run.await().text
        assertTrue("confirmed" in result && "partial" in result)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun executorAndFreeTextStagesHaveNoSubmissionTool() {
        for (phase in listOf("Исполнение", "Перенос", PreparationPhase)) {
            withAgent(phase = phase) { engine, ask ->
                val run = async { ask() }
                val event = engine.sent.receive()
                assertNull(engine.sessionTool)
                assertFalse("heartbeat submit" in event.text)
                engine.complete(event)
                assertEquals("done", run.await().text)
            }
        }
    }

    @Test
    fun unavailableToolKeepsTheTextContract() = withAgent(phase = "Гипотезы") { engine, ask ->
        engine.supportsSessionTools = false
        val run = async { ask() }
        val event = engine.sent.receive()
        assertFalse("heartbeat submit" in event.text)
        val array = """[{"prompt":"original"}]"""
        engine.completeWith(event, listOf(part("reply", array)))
        assertEquals(array, run.await().text)
    }

    @Test
    fun cancelledTurnCannotAcceptALateResult() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { ask() }
        engine.sent.receive()
        val tool = assertNotNull(engine.sessionTool)
        run.cancelAndJoin()
        assertNotNull(tool.submit("""{"hypotheses":[{"prompt":"late"}]}"""))
    }

    private fun submit(phase: String, format: Format, key: String, input: String, expected: String = input) =
        withAgent(phase = phase, format = format) { engine, ask ->
            val run = async { ask() }
            val event = engine.sent.receive()
            val tool = assertNotNull(engine.sessionTool)
            val properties = Json.parseToJsonElement(tool.inputSchema).jsonObject.getValue("properties").jsonObject
            assertTrue(key in properties)
            assertFalse("kind" in properties)
            assertTrue("heartbeat submit" in event.text)
            assertNotNull(tool.submit("{}"))
            assertNull(tool.submit(input))
            assertNull(tool.submit(input))
            engine.completeWith(event, listOf())
            assertEquals(expected, run.await().text)
            assertEquals(1, engine.prompts.size)
            assertNotNull(tool.submit(input))
        }
}

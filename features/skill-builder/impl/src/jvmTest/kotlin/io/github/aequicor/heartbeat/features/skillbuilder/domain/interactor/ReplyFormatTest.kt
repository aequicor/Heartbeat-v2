package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

internal class ReplyFormatTest {

    @Test
    fun commandCorrectionLocatesRunInsideUnclosedChanges() {
        val text = """{"kind":"Proposal","message":"${"x".repeat(29_000)}","changes":{"hypotheses":[],"run":"Start"}"""
        val error = assertNotNull(Format.Command.problem(text))
        assertTrue("changes" in error && "run" in error && "}" in error, error)
    }

    @Test
    fun repeatedMalformedCommandGetsSpecificFeedback() = runTest {
        val invalid = """{"kind":"Proposal","message":"x","changes":{"repeats":"2"}}"""
        val valid = invalid.replace("\"2\"", "2")
        val prompts = mutableListOf<String>()
        val final = Reply(invalid).correctFormat(Format.Command) { number, prompt ->
            prompts += prompt
            Reply(if (number == 1) invalid else valid)
        }
        assertEquals(valid, final.text)
        assertEquals(2, prompts.size)
        assertTrue(prompts.all { "repeats" in it })
        assertTrue("identical" in prompts.last() && prompts.first() != prompts.last())
    }

    @Test
    fun emptyRequiredTextInLaterElementsRequestsCorrection() {
        val criteria = """{"criteria":[{"title":"A","levels":["a","b","c"]},
            {"title":"B","levels":["a"," ","c"]}]}"""
        assertNotNull(Format.Criteria.problem(criteria))
        assertNotNull(Format.Criteria.problem("""{"criteria":[{"title":" ","levels":["a","b","c"]}]}"""))
        val question = """{"kind":"Question","message":"Which?","options":["One"," "]}"""
        assertNotNull(Format.Command.problem(question))
    }

    @Test
    fun draftReasonsMustBePresentWhenSupplied() {
        val answer = """{"kind":"Proposal","message":"x","reasons":{"prompt":"ok","limit":""}}"""
        assertNotNull(Format.Command.problem(answer))
    }

    @Test
    fun typedNumbersAndBusinessRulesDoNotTriggerCorrection() {
        val criteria = """{"criteria":[{"title":"A","levels":["a","b","c"],"weight":1.25,"gate":null},
            {"title":"B","levels":["a","b","c"],"weight":0,"gate":5}]}"""
        assertNull(Format.Criteria.problem(criteria))
        assertNull(Format.Edits.problem("""{"edits":[{"line":1,"replacement":"x"}]}"""))
        assertNull(Format.Files.problem("""{"files":[{"source":1,"edits":[{"line":1,"replacement":"y"}]}]}"""))
        assertNull(Format.Command.problem("""{"kind":"Delegate","message":"x","tasks":["same","same"]}"""))
        assertNull(Format.Hypotheses.problem("""[{"files":{"AGENTS.md":"Add rule"}}]"""))
    }

    @Test
    fun mixedStringListsAndHypothesesRejectMisplacedObjects() {
        assertNotNull(Format.Exclusions.problem("""{"paths":["cache",{"path":"tmp"}]}"""))
        val malformed = """[{"prompt":"ok"},{"files":{"AGENTS.md":42}}]"""
        assertNotNull(Format.Hypotheses.problem(malformed))
        assertNotNull(Format.Discussion.problem(malformed))
        assertNotNull(Format.Criteria.problem("""{"criteria":[{"title":"A","levels":["a","b",{}]}]}"""))
    }

    @Test
    fun criteriaRejectQuotedWeightInSecondItem() {
        val answer = """{"criteria":[{"title":"A","levels":["a","b","c"]},
            {"title":"B","levels":["a","b","c"],"weight":"1.25"}]}"""
        assertNotNull(Format.Criteria.problem(answer))
    }

    @Test
    fun criteriaRejectQuotedGate() {
        assertNotNull(Format.Criteria.problem("""{"criteria":[{"title":"B","levels":["a","b","c"],"gate":"2"}]}"""))
    }

    @Test
    fun editRejectsQuotedLineInSecondItem() {
        val text = """{"edits":[{"line":1,"replacement":"a"},{"line":"2","replacement":"b"}]}"""
        assertNotNull(Format.Edits.problem(text))
    }

    @Test
    fun fileBatchRejectsQuotedSource() {
        assertNotNull(Format.Files.problem("""{"files":[{"source":1,"edits":[]},{"source":"2","edits":[]}]}"""))
    }

    @Test
    fun commandChecksTransferIdType() {
        assertNotNull(Format.Command.problem("""{"kind":"Proposal","message":"x","changes":{"transferId":5}}"""))
        assertNull(Format.Command.problem("""{"kind":"Proposal","message":"x","changes":{"transferId":null}}"""))
    }

    @Test
    fun commandChecksEachTask() {
        assertNotNull(Format.Command.problem("""{"kind":"Delegate","message":"x","tasks":["ok"," "]}"""))
        assertNotNull(Format.Command.problem("""{"kind":"Delegate","message":"x","tasks":["ok",{"task":4}]}"""))
    }

    @Test
    fun evaluatorCorrectsWrongTypesAfterAValidRowWithoutOverwritingIt() = runTest {
        val text = """{"rows":[{"id":1,"level":3,"evidence":"confirmed"},
            {"id":2,"level":"2","evidence":"partial"}],"regressions":[]}"""
        var calls = 0
        val answer = Reply(text).correctFormat(Format.Assessment) { _, instruction ->
            calls++
            assertTrue("rows[1].level" in instruction)
            Reply("""{"rows":[{"id":1,"level":1,"evidence":"changed"},
                {"id":2,"level":2,"evidence":"partial"}],"regressions":[]}""")
        }
        assertEquals(1, calls)
        val progress = AssessmentProgress(Rubric(listOf(Criterion(title = "A"), Criterion(title = "B"))))
        progress.include(answer.text)
        assertEquals(listOf(3, 2), progress.levels)
        assertEquals(listOf("confirmed", "partial"), progress.evidence)
        assertNull(progress.followUpIds)
    }

    @Test
    fun evaluatorValidatesPresentReportFieldsAndStillAllowsPartialGrades() {
        val partial = """{"rows":[{"id":2,"level":null,"evidence":"no data"}],"regressions":[]}"""
        assertNull(Format.Assessment.problem(partial))
        assertNotNull(Format.Assessment.problem(partial.replace("[]", "{}")))
        assertNotNull(Format.Assessment.problem(partial.replace("null", "true")))
        assertNotNull(Format.Assessment.problem(partial.replace("no data", "")))
        assertNull(Format.Regressions.problem("""{"regressions":[]}"""))
    }

    @Test
    fun onlyMalformedStructuredRepliesNeedCorrection() {
        val invalid = mapOf(
            Format.Exclusions to "{}",
            Format.Criteria to """{"criteria":[]}""",
            Format.Hypotheses to """[{"files":42}]""",
            Format.Discussion to """{"reply":5}""",
            Format.Command to """{"kind":"Answer","message":true}""",
            Format.Assessment to """{"rows":"missing"}""",
            Format.Regressions to """{"regressions":null}""",
            Format.Edits to """{"files":[]}""",
            Format.Files to """{"edits":[]}""",
        )
        for ((format, text) in invalid) {
            assertNotNull(format.problem(text), format.name)
            assertNotNull(format.problem("   "), format.name)
        }
        assertNotNull(Format.Command.problem("""{"kind":"Proposal","message":"Edit","changes":{"limit":"2"}}"""))
        assertNull(Format.Text.problem("broken"))
        assertNull(Format.Text.problem(""))
        assertNull(Format.Exclusions.problem("""{"paths":[]}"""))
        assertNull(Format.Discussion.problem("Объяснение"))
        assertNull(Format.Discussion.problem("""{"reply":"Что изменить?"}"""))
        assertNull(Format.Edits.problem("""{"edits":[]}"""))
        assertNull(Format.Files.problem("""{"files":[]}"""))
        assertNull(Format.Regressions.problem("""{"regressions":[]}"""))
        assertNull(Format.Hypotheses.problem("""[{"files":{"../invalid":"unsafe"}}]"""))
        assertNull(Format.Hypotheses.problem("""[{"prompt":"a"},{"prompt":"b"}]"""))
        assertNull(Format.Command.problem("""{"kind":"Proposal","message":"Edit","changes":{"limit":99}}"""))
    }

    @Test
    fun assessmentCorrectsEachReplyAndKeepsTheAcceptedGradeAndEvidence() = runTest {
        val rubric = Rubric(listOf(Criterion(title = "first"), Criterion(title = "second")))
        val progress = AssessmentProgress(rubric)
        var calls = 0
        suspend fun ask(text: String): Reply {
            calls++
            val original = Reply("bad", artifacts = mapOf("img" to "data"), illustrations = listOf("img"),
                charge = ExecutionResult.Charge(0.1, "USD"))
            return original.correctFormat(Format.Assessment) { attempt, _ ->
                calls++
                Reply(if (attempt == 1) "[]" else text)
            }
        }
        val first = ask("""{"rows":[{"id":1,"level":3,"evidence":"ok"}],"regressions":[]}""")
        assertEquals(listOf("img"), first.illustrations)
        assertEquals("data", first.artifacts["img"])
        assertEquals(0.1, first.charge.amount)
        progress.include(first.text)
        assertEquals(listOf(2), progress.followUpIds)
        val next = ask("""{"rows":[{"id":2,"level":2,"evidence":"partial"}],"regressions":[]}""")
        progress.include(next.text)
        assertEquals(6, calls)
        assertEquals(listOf(3, 2), progress.levels)
        assertNull(progress.followUpIds)
        assertFailsWith<IllegalStateException> { ask("broken") }
        assertEquals(9, calls)
        assertTrue(progress.levels.all { it != null })
    }
}

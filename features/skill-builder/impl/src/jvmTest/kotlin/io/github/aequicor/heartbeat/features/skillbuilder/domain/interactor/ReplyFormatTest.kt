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

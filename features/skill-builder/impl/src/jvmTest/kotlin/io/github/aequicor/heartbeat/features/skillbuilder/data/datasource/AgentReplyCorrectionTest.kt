package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class AgentReplyCorrectionTest : AgentDataSourceFixture() {

    private companion object {
        const val ImageToolError = "[Turn failed: unsupported_parameter Part type input_image is not supported " +
            "in function_call_output: text parts only (Turn execution failed). " +
            "This reply was not completed — resolve the cause above, then resend.]"
    }

    @Test
    fun brokenHypothesesAreCorrectedTwiceInTheSameSession() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        engine.complete(original)
        val first = engine.sent.receive()
        assertEquals(0, engine.closed)
        assertTrue(first.promptFiles.isEmpty())
        assertFalse(original.text in first.text)
        engine.completeWith(first, listOf())
        val second = engine.sent.receive()
        assertEquals(0, engine.closed)
        val text = """[{"prompt":"New"}]"""
        engine.completeWith(second, listOf(SessionTimelineItem.AgentMessage("new", listOf(SessionContent.Text(text)))))
        assertEquals(text, run.await().text)
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun unreadableHypothesesStopAfterThreeCompletedTurns() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        repeat(3) { engine.completeWith(engine.sent.receive(), listOf()) }
        assertTrue("двух исправлений" in run.await().message.orEmpty())
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun correctionDoesNotReopenADisconnectedSession() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.complete(engine.sent.receive())
        engine.sent.receive()
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Failed)
        run.await()
        assertEquals(0, engine.reopened)
        assertEquals(2, engine.prompts.size)
    }

    @Test
    fun interruptedAuthoringTurnIsNeverCorrected() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Idle, SessionTurn.Status.Stopped, SessionTurn.StopReason.MaxTokens)
        assertTrue("лимит токенов" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun unexpectedPermissionDuringFormatCorrectionStopsTheTurn() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.complete(engine.sent.receive())
        engine.sent.receive()
        val permission = PendingPermission(
            "extra", "tool", "Unexpected", listOf(PermissionOption("yes", "Yes", "allow_once")),
        )
        engine.requestPermission(permission)
        assertTrue("новое действие" in run.await().message.orEmpty())
        assertTrue(engine.answers.isEmpty())
        assertEquals(2, engine.prompts.size)
    }

    @Test
    fun evaluatorReadsOneReportSplitAcrossMessages() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        val report = """{"rows":[{"id":1,"level":2,"evidence":"checked"}],"regressions":[]}"""
        engine.completeWith(original, listOf(
            SessionTimelineItem.AgentMessage("a", listOf(SessionContent.Text(report.take(30)))),
            SessionTimelineItem.AgentMessage("b", listOf(SessionContent.Text(report.drop(30)))),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(report, run.await().text)
    }

    @Test
    fun evaluatorWaitsForBackgroundTestsBeforeCorrectingTheReport() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val tests = build("gradlew test").copy(title = "[background] Run existing unit tests")
        engine.completeWith(engine.sent.receive(), listOf(tests, part("progress", "Жду завершения тестов")))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(0, engine.closed)
        engine.finishBackground(tests, part("partial", """{"rows":["""))
        val first = engine.sent.receive()
        engine.completeWith(first, listOf(part("retry", """{"rows":[""")))
        val correction = engine.sent.receive()
        val report = """{"rows":[{"id":11,"level":2,"evidence":"checked"}],"regressions":[]}"""
        engine.completeWith(correction, listOf(part("report", report)))
        assertEquals(report, run.await().text)
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun evaluatorReadsTheLateReportWithoutSendingACorrection() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val tests = build("gradlew test")
        engine.completeWith(engine.sent.receive(), listOf(tests, part("progress", "Жду завершения тестов")))
        runCurrent()
        val report = """{"rows":[{"id":11,"level":2,"evidence":"checked"}],"regressions":[]}"""
        engine.finishBackground(tests)
        runCurrent()
        engine.finishBackground(tests, part("report", report))
        assertEquals(report, run.await().text)
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun evaluatorCanBeCancelledWhileWaitingForBackgroundTests() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(build("gradlew test")))
        runCurrent()
        assertTrue(run.isActive)
        run.cancelAndJoin()
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun evaluatorNeverCorrectsWithAnOutstandingPermission() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(build("gradlew test")))
        runCurrent()
        engine.requestPermission(PendingPermission("extra", "tool", "Unexpected", listOf(
            PermissionOption("yes", "Yes", "allow_once"),
        )))
        assertTrue("изменилась" in run.await().message.orEmpty())
        assertTrue(engine.answers.isEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun evaluatorDoesNotCorrectAnotherTurn() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        val event = engine.sent.receive()
        val tests = build("gradlew test")
        engine.completeWith(event, listOf(tests))
        runCurrent()
        engine.complete(event.copy(turnId = "other"))
        engine.finishBackground(tests)
        assertTrue("изменилась" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun stalledBackgroundTestsDoNotTriggerAnotherRequest() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(build("gradlew test")))
        advanceTimeBy(limits.commandMillis)
        assertTrue("за отведённое время" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun evaluatorCorrectsOnlyBrokenRowsInTheOriginalSession() = withAgent(phase = "Оценка") { engine, ask ->
        fun message(id: String, text: String) = SessionTimelineItem.AgentMessage(id, listOf(SessionContent.Text(text)))
        val run = async { ask() }
        val original = engine.sent.receive()
        val first = """{"rows":[{"id":1,"level":3,"evidence":"confirmed"},
            {"id":2,"level":"2","evidence":"partial"}],"regressions":[]}"""
        engine.completeWith(original, listOf(message("a", first)))
        val correction = engine.sent.receive()
        assertTrue("rows[1].level" in correction.text)
        assertEquals(0, engine.closed)
        assertTrue(correction.promptFiles.isEmpty())
        engine.completeWith(correction, listOf(message("b", """{"rows":[""")))
        val second = engine.sent.receive()
        assertEquals(0, engine.closed)
        val fixed = """{"rows":[{"id":2,"level":2,"evidence":"partial"}],"regressions":[]}"""
        engine.completeWith(second, listOf(message("c", fixed.take(20)), message("d", fixed.drop(20))))
        val report = run.await()
        assertTrue("confirmed" in report.text && "partial" in report.text)
        assertEquals(2, engine.notices.size)
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun splitExclusions() = splitReply(Format.Exclusions, """{"paths":["build","out"]}""")

    @Test
    fun splitHypotheses() = splitReply(Format.Hypotheses, """[{"prompt":"Check index [1]"}]""")

    @Test
    fun splitDiscussion() = splitReply(Format.Discussion, """{"reply":"Проверю папку"}""")

    @Test
    fun splitDiscussionEdit() = splitReply(Format.Discussion, """[{"prompt":"New version"}]""")

    @Test
    fun splitCriteria() = splitReply(Format.Criteria, """{"criteria":[{"title":"A","levels":["a","b","c"]}]}""")

    @Test
    fun splitCommand() = splitReply(Format.Command, """{"kind":"Answer","message":"Готово"}""")

    @Test
    fun splitEdits() = splitReply(Format.Edits, """{"edits":[{"line":1,"replacement":"x"}]}""")

    @Test
    fun splitFiles() = splitReply(Format.Files, """{"files":[{"source":1,"edits":[]}]}""")

    @Test
    fun splitRegressions() = splitReply(Format.Regressions, """{"regressions":["one"]}""")

    @Test
    fun freeTextUsesTheLastMessageEvenWhenThePartsLookLikeJson() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(part("a", "["), part("b", "1]")))
        assertEquals("1]", run.await().text)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun correctionReadsTheWholeNewArrayAndDoesNotUseReasoning() = withAgent(format = Format.Hypotheses) { engine, ask ->
        val run = async { ask() }
        val malformed = """[{"prompt":"ok"},{"prompt":42}]"""
        engine.completeWith(engine.sent.receive(), listOf(part("a", malformed)))
        val correction = engine.sent.receive()
        val fixed = """[{"prompt":"ok"},{"prompt":"updated"}]"""
        engine.completeWith(correction, listOf(
            part("b", fixed.take(10)), part("reason", "thinking").copy(reasoning = true), part("c", fixed.drop(10)),
        ))
        assertEquals(fixed, run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun commandCannotBeExtractedFromASplitMarkdownExample() = withAgent(format = Format.Command) { engine, ask ->
        val run = async { ask() }
        val command = """{"kind":"Trial","message":"EXAMPLE"}"""
        val chunks = listOf(part("a", "```json\n"), part("b", command), part("c", "\n```"))
        engine.completeWith(engine.sent.receive(), chunks)
        runCurrent()
        assertEquals(2, engine.prompts.size)
        val answer = """{"kind":"Answer","message":"Done"}"""
        engine.completeWith(engine.sent.receive(), listOf(part("d", answer)))
        assertEquals(answer, run.await().text)
    }

    @Test
    fun fragmentsCannotCrossAToolOrUserMessage() {
        val boundaries = listOf(
            SessionTimelineItem.ToolCall("id", "read", ToolCallStatus.COMPLETED),
            SessionTimelineItem.UserMessage("user", listOf(SessionContent.Text("Next"))),
        )
        for (boundary in boundaries) withAgent(format = Format.Exclusions) { engine, ask ->
            val run = async { ask() }
            val first = engine.sent.receive()
            val text = """{"paths":["cache"]}"""
            engine.completeWith(first, listOf(part("a", text.take(11)), boundary, part("b", text.drop(11))))
            runCurrent()
            assertEquals(2, engine.prompts.size)
            engine.completeWith(engine.sent.receive(), listOf(part("c", text)))
            assertEquals(text, run.await().text)
        }
    }

    @Test
    fun splitCriteriaFollowingAProgressMessage() = withAgent(format = Format.Criteria) { engine, ask ->
        val run = async { ask() }
        val json = """{"criteria":[{"title":"Order","levels":["a","b","c"]}]}"""
        engine.completeWith(engine.sent.receive(), listOf(
            part("progress", "Определяю критерии"),
            part("open", "```json\n" + json.take(15)),
            part("end", json.drop(15) + "\n```"),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(json, run.await().text)
    }

    @Test
    fun brokenSplitDiscussionEditIsNotMistakenForText() = withAgent(format = Format.Discussion) { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(part("a", """[{"prompt":"""), part("b", "oops}]")))
        runCurrent()
        assertEquals(2, engine.prompts.size)
        val text = """[{"prompt":"Corrected"}]"""
        engine.completeWith(engine.sent.receive(), listOf(part("c", text)))
        assertEquals(text, run.await().text)
    }

    @Test
    fun invalidSecondCriterionGetsOneCorrectionInTheSameSession() = withAgent(format = Format.Criteria) { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        val good = """{"criteria":[{"title":"A","levels":["a","b","c"]},
            {"title":"B","levels":["d","e","f"],"gate":2}]}"""
        val bad = good.replace(":2", ":\"2\"")
        engine.completeWith(original, listOf(part("first", bad.take(30)), part("last", bad.drop(30))))
        val correction = engine.sent.receive()
        assertTrue("gate" in correction.text)
        assertTrue(correction.promptFiles.isEmpty())
        assertEquals(0, engine.closed)
        engine.completeWith(correction, listOf(part("corrected", good.take(45)), part("tail", good.drop(45))))
        assertEquals(good, run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun providerImageToolErrorSkipsJsonCorrections() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        val original = engine.sent.receive()
        engine.completeWith(original, listOf(
            part("status", "Проверю изображение разметки"),
            SessionTimelineItem.ToolCall("read", "Read .attachment-test.png", ToolCallStatus.COMPLETED),
            part("error", ImageToolError),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        val message = run.await().message.orEmpty()
        assertTrue("input_image" in message && "function_call_output" in message)
        assertTrue("текст" in message)
        assertFalse("JSON" in message)
        assertTrue(engine.notices.isEmpty())
        assertEquals(1, engine.closed)
    }

    @Test
    fun providerImageToolErrorDuringCorrectionStopsImmediately() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.complete(engine.sent.receive())
        engine.completeWith(engine.sent.receive(), listOf(part("error", ImageToolError)))
        runCurrent()
        assertEquals(2, engine.prompts.size)
        assertTrue("unsupported_parameter" in run.await().message.orEmpty())
        assertEquals(1, engine.notices.size)
    }

    @Test
    fun providerImageToolErrorQuotedByEvaluatorIsEvidence() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val answer = """{"rows":[{"id":1,"level":null,"evidence":"$ImageToolError"}],"regressions":[]}"""
        engine.completeWith(engine.sent.receive(), listOf(part("report", answer)))
        assertEquals(answer, run.await().text)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun providerImageToolErrorSplitAfterProgressIsStillTerminal() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(
            part("status", "Проверяю вложение"),
            part("start", ImageToolError.take(8)),
            part("end", ImageToolError.drop(8)),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertTrue("unsupported_parameter" in run.await().message.orEmpty())
        assertTrue(engine.notices.isEmpty())
    }

    @Test
    fun workerImageRefusalCannotPassAsTheTaskAnswer() = withAgent(hasChanges = { true }) { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(
            SessionTimelineItem.ToolCall("read", "Read image.png", ToolCallStatus.COMPLETED),
            part("start", ImageToolError.take(11)),
            part("end", ImageToolError.drop(11)),
        ))
        assertTrue("input_image" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
        assertTrue(engine.notices.isEmpty())
    }

    @Test
    fun sharedResearchRejectsImageRefusal() = withAgent(phase = AgentDataSource.PreparationPhase) { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(part("error", ImageToolError)))
        assertTrue("function_call_output" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun workerCanQuoteImageRefusalInAReport() = withAgent { engine, ask ->
        val run = async { ask() }
        val quote = "Ошибка из журнала: $ImageToolError"
        engine.completeWith(engine.sent.receive(), listOf(part("answer", quote)))
        assertEquals(quote, run.await().text)
    }
}

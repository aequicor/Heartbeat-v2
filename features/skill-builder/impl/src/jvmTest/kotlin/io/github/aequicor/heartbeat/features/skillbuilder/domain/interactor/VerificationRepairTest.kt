package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

internal class VerificationRepairTest : VerificationFixture() {

    @Test
    fun kotlinCompilerLocationFromWorkerRepairsOnlyTheCopyAndRetestsTheFrozenModule() = runBlocking {
        kotlinRepair = true
        proposal = """{"edits":[{"line":70,"replacement":"$fixedLine"}]}"""
        val checks = mutableListOf<String>()
        val result = execute(CheckDataSource { directory, command ->
            checks += command
            assertTrue(command.endsWith(" :shared:jvmTest"))
            val line = Files.readAllLines(Path.of(directory, trigger))[69]
            if (checks.size == 1) {
                assertEquals(badLine, line)
                CheckDataSource.Outcome(1, "Compilation error. See log for more details")
            } else {
                assertEquals(fixedLine, line)
                CheckDataSource.Outcome(0, "BUILD SUCCESSFUL")
            }
        })
        assertEquals(2, checks.size)
        assertEquals(checks.first(), checks.last())
        assertEquals(listOf("Исполнение", "Исправление сборки", "Оценка"), promptLog.map { it.first })
        val repair = checkNotNull(result.buildRepair)
        assertTrue(repair.accepted)
        assertEquals(trigger, repair.path)
        assertTrue(badLine in repair.original.implementationDiff)
        assertTrue(fixedLine in checkNotNull(result.artifacts).implementationDiff)
        assertEquals(ExecutionResult.Verification.Assessed, result.verification)
        assertEquals(Gate.Passed, result.gate)
        assertEquals(100.0, result.quality)
    }

    @Test
    fun compilerRepairIsAnIndependentTurnOverAnIsolatedCopyWithBothChecksRecorded() = runBlocking {
        val row = correctBuild(testExit = 0)
        assertEquals(listOf("Исполнение", "Исправление сборки", "Оценка"), promptLog.map { it.first })
        assertEquals("main-task", promptLog.first().second)
        assertEquals(listOf(false, true), row.outcomes.map { it.passed })
        assertEquals(listOf(1, 2), row.outcomes.map { it.attempt })
        assertEquals(Gate.Passed, row.gate)
        assertEquals(3, row.charges.size)
        assertTrue(checkNotNull(row.buildRepair).accepted)
        assertTrue("missing" in checkNotNull(row.buildRepair).original.implementationDiff)
        assertTrue("value = price" in checkNotNull(row.artifacts).implementationDiff)
        assertEquals(3, records.size)
        assertEquals(records[0].artifacts, row.buildRepair.original)
        assertEquals(row, Json.decodeFromString<ExecutionResult>(Json.encodeToString(row)))
        assertTrue(temporary.none { Files.exists(it) })
        val replay = resume(records[1])
        assertEquals(row.artifacts, replay.artifacts)
        assertEquals(row.outcomes, replay.outcomes)
        assertEquals(1, promptLog.count { it.first == "Исправление сборки" })
    }

    @Test
    fun failureOfATestAfterTheFixKeepsTheOriginalFailureInsteadOfAwardingPoints() = runBlocking {
        val row = correctBuild(testExit = 1)
        assertEquals(0.0, row.quality)
        assertEquals(Gate.Failed, row.gate)
        val repair = checkNotNull(row.buildRepair)
        assertFalse(repair.accepted)
        assertEquals(false, repair.retest.single().passed)
        assertEquals(row.artifacts, repair.original)
        assertEquals(false, row.finalOutcomes.single().passed)
    }

    @Test
    fun aBrokenReplyDoesNotReexecuteTheWorkerOrModifyThePatch() = runBlocking {
        proposal = "not a valid correction"
        var checks = 0
        val row = execute(CheckDataSource { _, _ ->
            checks++
            CheckDataSource.Outcome(1, "Cart.ts(2,15): error TS2304: Cannot find name 'missing'.")
        })
        assertEquals(1, checks)
        assertEquals(1, promptLog.count { it.first == "Исполнение" })
        assertEquals(0.0, row.quality)
        assertEquals(row.artifacts, checkNotNull(row.buildRepair).original)
    }

    @Test
    fun interruptedCorrectionKeepsRawEvidenceAndNeverRequestsAnotherCorrectionOnResume() = runBlocking {
        proposal = "cancel"
        assertFailsWith<CancellationException> {
            execute(CheckDataSource { _, _ ->
                CheckDataSource.Outcome(1, "Cart.ts(2,15): error TS2304: Cannot find name 'missing'.")
            })
        }
        val pending = records.last()
        assertTrue(pending.assessmentReady)
        val row = resume(pending)
        assertEquals(0.0, row.quality)
        assertEquals(listOf("Исполнение", "Исправление сборки", "Оценка"), promptLog.map { it.first })
        assertTrue(temporary.none { Files.exists(it) })
    }

    @Test
    fun twoFilesShareOneReviewerAndOneRetest() = runBlocking {
        includeSecondSource = true
        proposal = """
            {"files":[
                {"source":1,"edits":[{"line":2,"replacement":"const value = price;"}]},
                {"source":2,"edits":[{"line":2,"replacement":"const item = sku;"}]}
            ]}
        """.trimIndent()
        var checks = 0
        val row = execute(CheckDataSource { directory, _ ->
            if (++checks == 1) {
                CheckDataSource.Outcome(1, """
                    Cart.ts(2,15): error TS2304: Cannot find name 'missing'.
                    Basket.ts(2,14): error TS2304: Cannot find name 'unknownKey'.
                """.trimIndent())
            } else {
                assertTrue("value = price" in Files.readString(Path.of(directory, "Cart.ts")))
                assertTrue("item = sku" in Files.readString(Path.of(directory, "Basket.ts")))
                CheckDataSource.Outcome(0, "OK")
            }
        })
        assertEquals(2, checks)
        assertEquals(listOf("Исполнение", "Исправление сборки", "Оценка"), promptLog.map { it.first })
        assertEquals(listOf("Cart.ts", "Basket.ts"), checkNotNull(row.buildRepair).paths)
        assertTrue(row.buildRepair.accepted)
        assertEquals(Gate.Passed, row.gate)
    }

    private suspend fun correctBuild(testExit: Int): ExecutionResult {
        proposal = """{"edits":[{"line":2,"replacement":"const value = price;"}]}"""
        var runs = 0
        val row = execute(CheckDataSource { directory, command ->
            assertEquals("npm run test", command)
            val code = Files.readString(Path.of(directory).resolve("Cart.ts"))
            if (++runs == 1) {
                assertTrue("missing" in code)
                CheckDataSource.Outcome(1, "Cart.ts(2,15): error TS2304: Cannot find name 'missing'.")
            } else {
                assertTrue("const value = price;" in code)
                CheckDataSource.Outcome(testExit, if (testExit == 0) "OK" else "Failed test")
            }
        })
        assertEquals(2, runs)
        return row
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

internal class VerificationWorkflowTest : VerificationFixture() {

    @Test
    fun completedReviewWithoutFileChangesReachesAssessment() = runBlocking {
        reviewOnly = true
        val result = execute(CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "ok") })
        assertEquals(listOf("Исполнение", "Оценка"), promptLog.map { it.first })
        assertEquals("Review complete", result.response)
        assertTrue(result.response in promptLog.last().second)
        assertTrue(checkNotNull(result.artifacts).changedFiles.isEmpty())
        assertNull(result.failure)
    }

    @Test
    fun captureErrorKeepsTheWorkerReplyWithoutRepeatingTheScanOrAssessingAnEmptyDiff() = runBlocking {
        reviewOnly = true
        var scans = 0
        val checker = CheckDataSource { _, _ -> error("Checks must not run without evidence") }
        val failure = assertFailsWith<StructuredFailureException> {
            execute(checker, wrap = { trial ->
                object : WorkspaceDataSource.Trial by trial {
                    override suspend fun capture(): ExecutionResult.Artifacts {
                        scans++
                        error("CfAPI не удалось получить список файлов (Win32 5). Папка «app/src».")
                    }
                }
            })
        }
        assertEquals(1, scans)
        assertEquals(ExecutionResult.Failure.Stage.Capture, failure.failure.stage)
        assertEquals(listOf("Исполнение"), promptLog.map { it.first })
        val saved = records.single()
        assertEquals("Review complete", saved.response)
        assertTrue("Win32 5" in saved.failure?.message.orEmpty())
        assertFalse(saved.assessmentReady)
        assertTrue(saved.artifacts?.missing.orEmpty().isNotEmpty())
    }

    @Test
    fun completedFileEditsReachAssessmentWithoutAFinalWorkerMessage() = runBlocking {
        noFinalText = true
        val result = execute(CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "ok") })
        assertEquals(listOf("Исполнение", "Оценка"), promptLog.map { it.first })
        assertTrue("task.txt" in promptLog.last().second)
        assertEquals("", result.response)
        assertEquals(100.0, result.quality)
        assertTrue(records.first().assessmentReady)
        assertEquals(records.first().artifacts, result.artifacts)
        assertNull(result.failure)
    }

    @Test
    fun oneOrdinaryTurnForAStaleExperimentEvenWhenTheIndependentCheckFails() = runBlocking {
        val commands = mutableListOf<String>()
        val result = execute(CheckDataSource { directory, command ->
            commands.add(command)
            val copy = Path.of(directory)
            temporary.add(copy)
            Files.writeString(copy.resolve("probe.log"), "temporary")
            CheckDataSource.Outcome(1, "failed test")
        })
        assertEquals(listOf("npm run test"), commands)
        assertEquals(listOf("Исполнение", "Оценка"), promptLog.map { it.first })
        assertEquals("main-task", promptLog.first().second)
        assertEquals(Gate.Failed, result.gate)
        assertEquals(100.0, result.quality)
        assertTrue(temporary.none { Files.exists(it) })
        assertEquals(2, records.size)
        assertEquals(result, Json.decodeFromString<ExecutionResult>(Json.encodeToString(result)))
    }

    @Test
    fun fillsOnlyMissingCriteriaUsingTheSameExecutionAndOriginalNumbers() = runBlocking {
        rubric = Rubric(listOf(
            Criterion(title = "first criterion", gate = 3),
            Criterion(title = "second criterion", levels = List(5) { "description" }, weight = 2.0),
            Criterion(title = "third criterion"),
        ))
        evaluation = """{"rows":[{"id":2,"level":null,"evidence":"unknown"},
            {"id":1,"level":3,"evidence":"original reason"}],"regressions":["first regression"],
            "checks":["first check"],"reportMarkdown":"first report"}"""
        supplement = {
            """{"rows":[{"id":3,"level":1,"evidence":"third reason"},
                {"id":1,"level":1,"evidence":"should not replace"},
                {"id":2,"level":4,"evidence":"second reason"}],"regressions":["next regression"],
                "checks":["second check"],"reportMarkdown":"second report"}"""
        }
        var checks = 0
        val result = execute(CheckDataSource { _, _ ->
            checks++
            CheckDataSource.Outcome(0, "OK")
        })

        assertEquals(1, checks)
        assertEquals(listOf("Исполнение", "Оценка", "Оценка"), promptLog.map { it.first })
        val request = promptLog.last().second
        assertTrue("original ids 2, 3" in request)
        assertTrue("exactly 2" in request)
        assertTrue("2. second criterion" in request && "3. third criterion" in request)
        assertFalse("first criterion" in request || "original reason" in request)
        assertTrue("main-task" in request && "task.txt" in request)
        assertEquals(listOf(3, 4, 1), result.levels)
        assertEquals(listOf("original reason", "second reason", "third reason"), result.evidence)
        assertEquals(62.5, result.quality)
        assertEquals(Gate.Passed, result.gate)
        assertEquals(3, result.charges.size)
        assertEquals(listOf("first regression", "next regression"), result.regressions)
        assertEquals(listOf("first check", "second check"), result.checks)
        assertTrue("first report\n\n---\n\nsecond report" in result.reportMarkdown)
        assertTrue("heading for the follow-up in the language of the original prompt" in request)
        assertTrue(records.all { it.id == result.id && it.artifacts == result.artifacts })
    }

    @Test
    fun duplicateInvalidAndUnjustifiedLevelsAreRequestedAgainButZeroIsFinal() = runBlocking {
        rubric = Rubric(List(4) { Criterion(title = "item-${it + 1}") })
        evaluation = """{"rows":[{"id":1,"level":1,"evidence":"confirmed zero"},
            {"id":2,"level":3,"evidence":"one"},{"id":2,"level":1,"evidence":"two"},
            {"id":3,"level":5,"evidence":"invalid"},{"id":4,"level":3}],"regressions":[]}"""
        supplement = {
            """{"rows":[{"id":4,"level":2,"evidence":"fourth"},{"id":2,"level":3,"evidence":"second"},
                {"id":3,"level":3,"evidence":"third"}],"regressions":[]}"""
        }
        val result = resume(checkpoint())
        assertEquals(listOf(1, 3, 3, 2), result.levels)
        assertEquals(62.5, result.quality)
        assertEquals(2, promptLog.size)
        assertFalse("item-1" in promptLog.last().second)
        assertTrue("original ids 2, 3, 4" in promptLog.last().second)
    }

    @Test
    fun confirmedBuildFailureDoesNotRequestMoreLevels() = runBlocking {
        evaluation = """{"rows":[],"regressions":[]}"""
        val result = resume(checkpoint(VerificationOutcome("Сборка", false, "compile failed")))
        assertEquals(0.0, result.quality)
        assertEquals(ExecutionResult.Verification.CompileFailed, result.verification)
        assertEquals(1, promptLog.size)
    }

    @Test
    fun finalCompilationFailureDoesNotRequireAKnownCompilerOrMessageFormat() = runBlocking {
        val diagnostic = "custom toolchain rejected the final module"
        evaluation = """{"rows":[{"id":1,"level":3,"evidence":"done"}],"regressions":[],
            "compilation":"failed","compilerError":"$diagnostic"}"""
        val row = resume(checkpoint())
        assertEquals(ExecutionResult.Verification.CompileFailed, row.verification)
        assertEquals(Gate.Failed, row.gate)
        assertEquals(0.0, row.quality)
        assertEquals(listOf(diagnostic), row.evidence)
        assertEquals(listOf("Оценка"), promptLog.map { it.first })
    }

    @Test
    fun finalAssessmentSurvivesAnIntermediateFailureOrAnInapplicableBuild() = runBlocking {
        intermediateFailure = true
        for (status in listOf("passed", "unknown")) {
            evaluation = """{"rows":[{"id":1,"level":3,"evidence":"verified"}],"regressions":[],
                "compilation":"$status"}"""
            val row = resume(checkpoint().copy(response = "An earlier compilation failed."))
            assertEquals(ExecutionResult.Verification.Assessed, row.verification)
            assertEquals(100.0, row.quality)
            assertEquals(Gate.Passed, row.gate)
        }
    }

    @Test
    fun regressionSupplementSurvivesCancellationAndCannotOverwriteLevels() = runBlocking {
        evaluation = """{"rows":[{"id":1,"level":2,"evidence":"first"}],"reportMarkdown":"first report"}"""
        supplement = { throw CancellationException("stop") }
        assertFailsWith<CancellationException> { resume(checkpoint()) }
        val pending = records.last { it.assessmentReady && it.levels.singleOrNull() == 2 }
        supplement = { """{"rows":[{"id":1,"level":3,"evidence":"ignore"}],"regressions":["risk"]}""" }
        val result = resume(pending)
        assertEquals(3, promptLog.size)
        assertTrue(promptLog.takeLast(2).all { "Do not regrade" in it.second })
        assertEquals(listOf(2), result.levels)
        assertEquals(listOf("first"), result.evidence)
        assertEquals(listOf("risk"), result.regressions)
        assertEquals("first report", result.reportMarkdown)
    }

    @Test
    fun repeatedUnknownDoesNotInventScoresOrLoopAndReusesFrames() = runBlocking {
        evaluation = """{"rows":[{"id":1,"level":null,"attempt":"check-ui","evidence":"no image",
            "alternative":"probe-ui","alternativeResult":"no display"}],
            "regressions":[]}"""
        val row = checkpoint(VerificationOutcome("Cart", true, "details", control = true)).copy(
            pendingImages = mapOf("a.png" to "frame"), pendingCaptions = mapOf("a.png" to "Cart"),
        )
        val result = resume(row)
        assertEquals(listOf("Оценка", "Оценка"), promptLog.map { it.first })
        assertEquals(listOf(listOf("frame"), listOf("frame")), frames)
        assertTrue(promptLog.all { "details" in it.second })
        assertEquals(row.pendingImages, storedImages.last())
        assertNull(result.quality)
        assertEquals(listOf<Int?>(null), result.levels)
        assertEquals(Gate.Undetermined, result.gate)
        assertEquals("check-ui — no image\nprobe-ui — no display", result.evidence.single())
    }

    @Test
    fun cancellationDuringFollowUpResumesOnlyMissingLevelsFromStoredEvidence() = runBlocking {
        rubric = Rubric(listOf(Criterion(title = "first criterion"), Criterion(title = "second criterion")))
        evaluation = """{"rows":[{"id":1,"level":2,"evidence":"first"}],"regressions":[]}"""
        val stop = CancellationException("stop follow-up")
        supplement = { throw stop }
        val failure = assertFailsWith<CancellationException> {
            execute(CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "ok") })
        }
        // Coroutine stack trace recovery may wrap cancellation across the IO dispatcher boundary.
        assertTrue(generateSequence<Throwable>(failure) { it.cause }.any { it === stop })
        val saved = Json.decodeFromString<ExecutionResult>(Json.encodeToString(records.last()))
        assertTrue(saved.assessmentReady)
        assertEquals(listOf(2, null), saved.levels)
        assertEquals(ExecutionResult.Failure.Kind.Cancelled, saved.failure?.kind)
        supplement = { """{"rows":[{"id":2,"level":3,"evidence":"second"}],"regressions":[]}""" }
        val result = resume(saved)
        assertEquals(listOf("Исполнение", "Оценка", "Оценка", "Оценка"), promptLog.map { it.first })
        assertTrue(promptLog.takeLast(2).all { "first criterion" !in it.second && "2. second criterion" in it.second })
        assertNull(result.failure)
        assertEquals(listOf("first", "second"), result.evidence)
        assertEquals(75.0, result.quality)
        assertEquals(3, result.charges.size)
    }

    @Test
    fun inaccessibleCommandNeverGrantsAdmission() = runBlocking {
        val result = execute(CheckDataSource { _, _ -> CheckDataSource.Outcome(null, "not found") })
        assertEquals(Gate.Undetermined, result.gate)
    }

    @Test
    fun hostCompilerErrorOverridesPerfectReviewAndSurvivesCheckpoint() = runBlocking {
        val diagnostic = "src/cart.ts(11,21): error TS2304: Cannot find name 'currency'."
        val output = "$diagnostic\n" + "additional output\n".repeat(300) + "specific failure"
        val result = execute(CheckDataSource { _, _ -> CheckDataSource.Outcome(1, output) })
        val pending = Json.decodeFromString<ExecutionResult>(Json.encodeToString(records.first()))
        val replay = resume(pending)

        assertEquals(listOf("Исполнение", "Оценка", "Оценка"), promptLog.map { it.first })
        assertTrue(promptLog.drop(1).all { diagnostic in it.second })
        for (row in listOf(result, replay)) {
            assertEquals(ExecutionResult.Verification.CompileFailed, row.verification)
            assertEquals(0.0, row.quality)
            assertEquals(listOf<Double?>(0.0), row.scores)
            assertEquals(listOf<Int?>(null), row.levels)
            assertEquals(Gate.Failed, row.gate)
            assertTrue(diagnostic in row.reportMarkdown)
            assertTrue(diagnostic in row.evidence.single())
            val completed = snapshot(row.copy(restored = true))
            assertTrue(diagnostic in completed.refinementFeedback(candidate))
            assertEquals(0.0, completed.mean(candidate.id))
        }
    }

    @Test
    fun previousAutomaticGradleCheckIsRecognizedWhenResumingWithoutAnyNewCommands() = runBlocking {
        val diagnostic = "e: ./lib/src/main/kotlin/Index.kt:11:6 Unresolved reference 'tokenCount'."
        val check = VerificationOutcome(VerificationOutcome.Automatic, false,
            "Тесты\nКод завершения 1\n> Task :lib:compileKotlin FAILED\n$diagnostic\nBUILD FAILED",
            target = "gradle:lib:test")
        val row = resume(checkpoint(check))
        assertEquals(0.0, row.quality)
        assertEquals(ExecutionResult.Verification.CompileFailed, row.verification)
        assertTrue(diagnostic in promptLog.single().second)
        val retry = resume(checkpoint(check, check.copy(attempt = 2, passed = true, detail = "BUILD SUCCESSFUL")))
        assertEquals(Gate.Passed, retry.gate)
        assertEquals(100.0, retry.quality)
        assertFalse(diagnostic in promptLog.last().second)
    }

    @Test
    fun aFailedTaskOrUnavailableToolDoesNotProveACompilerFailure() = runBlocking {
        val check = VerificationOutcome(VerificationOutcome.Automatic, false,
            "> Task :lib:compileKotlin FAILED\nCould not resolve dependencies.\nBUILD FAILED",
            target = "gradle:lib:test")
        val result = resume(checkpoint(check))
        assertEquals(Gate.Failed, result.gate)
        assertEquals(ExecutionResult.Verification.Assessed, result.verification)
        assertEquals(100.0, result.quality)

        val timeout = resume(checkpoint(check.copy(passed = null, detail = "Index.java:47: error: timed out")))
        assertEquals(Gate.Undetermined, timeout.gate)
        assertEquals(100.0, timeout.quality)
    }

    @Test
    fun legacyBuildStillZerosTheScoreAndANonBuildCheckDoesNot() = runBlocking {
        val build = VerificationOutcome("Сборка", false, "nonzero exit")
        assertEquals(0.0, resume(checkpoint(build)).quality)
        val different = build.copy(label = "Тесты", detail = "e: src/Index.kt:3:12 Syntax error")
        assertEquals(100.0, resume(checkpoint(different)).quality)
    }

    @Test
    fun oldAssessmentCheckpointDeduplicatesBeforePromptPersistenceAndReport() = runBlocking {
        val first = VerificationOutcome("Cart", true, "OK", control = true)
        val second = VerificationOutcome("Label", true, "OK", control = true)
        val third = VerificationOutcome("Payment", true, "OK", control = true)
        val initial = checkpoint(first, second, third).copy(
            pendingImages = linkedMapOf("a.png" to "cart", "b.png" to "cart", "c.png" to "payment"),
            pendingCaptions = mapOf("a.png" to "Cart", "b.png" to "Label", "c.png" to "Payment"),
        )
        val result = resume(Json.decodeFromString<ExecutionResult>(Json.encodeToString(initial)))
        assertEquals(listOf("cart", "payment"), frames.single())
        val expected = mapOf("a.png" to "cart", "c.png" to "payment")
        assertEquals(expected, records.first().pendingImages)
        assertEquals(expected, storedImages.last())
        assertEquals("Cart\nLabel", records.first().pendingCaptions["a.png"])
        assertEquals(2, result.reportMarkdown.lines().count { it.startsWith("![") })
        assertTrue("![Cart · Label](a.png)" in result.reportMarkdown)
        assertTrue("![Payment](c.png)" in result.reportMarkdown)
        assertTrue(result.pendingImages.isEmpty())
    }

    @Test
    fun invalidStoredImplementationNeverReachesAnAgent() = runBlocking {
        val altered = ExecutionResult.Artifacts(
            listOf("panel.kt"), implementationDiff = "different content", sha256 = "0".repeat(64),
        )
        val pending = checkpoint().copy(
            artifacts = altered, assessmentReady = false, failure = ExecutionResult.Failure(
                ExecutionResult.Failure.Stage.Execute, message = "Нет ответа агента",
            ),
        )
        assertFailsWith<IllegalStateException> { resume(pending) }
        assertTrue(promptLog.isEmpty())
        assertTrue(records.isEmpty())
    }

    @Test
    fun aPassingCheckDoesNotHideAnUnverifiedSecondModuleOrItsCompilerError() = runBlocking {
        val successful = VerificationOutcome(VerificationOutcome.Automatic, true, "BUILD SUCCESSFUL",
            target = "gradle:shop:jvmTest")
        val row = checkpoint(successful).copy(artifacts = ExecutionResult.Artifacts(
            changedFiles = listOf("shop/src/Price.kt", "shop/src/Cart.kt", "billing/src/Invoice.kt"),
        ))
        val available = listOf("gradle:shop:jvmTest", "gradle:billing:jvmTest")
        val unverified = resume(row, available)
        assertEquals(Gate.Undetermined, unverified.gate)
        assertNull(unverified.finalOutcomes.single().passed)
        assertTrue("BUILD SUCCESSFUL" in unverified.finalOutcomes.single().detail)
        assertTrue("нет подтверждения" in promptLog.single().second)

        val error = "e: billing/src/Invoice.kt:5:3 Unresolved reference 'total'"
        evaluation = """{"rows":[{"id":1,"level":3,"evidence":"done"}],"regressions":[],
            "compilation":"failed","compilerError":"$error"}"""
        val failed = resume(row, available)
        assertEquals(Gate.Failed, failed.gate)
        assertEquals(0.0, failed.quality)
        assertEquals(ExecutionResult.Verification.CompileFailed, failed.verification)
        assertTrue(error in failed.reportMarkdown)

        val covered = resume(row.copy(artifacts = ExecutionResult.Artifacts(
            changedFiles = listOf("shop/src/Price.kt", "shop/src/Cart.kt"),
        )), available)
        assertEquals(Gate.Passed, covered.gate)
        assertEquals(100.0, covered.quality)
    }

    @Test
    fun freshRunKeepsTheSingleConfiguredCommandButDoesNotClaimFullCoverage() = runBlocking {
        val commands = mutableListOf<String>()
        val result = execute(CheckDataSource { _, command ->
            commands.add(command)
            CheckDataSource.Outcome(0, "OK")
        }, secondModule = true)
        assertEquals(listOf("npm run test"), commands)
        assertEquals(Gate.Undetermined, result.gate)
        assertNull(result.finalOutcomes.single().passed)
        assertNull(records.first().finalOutcomes.single().passed)
        assertTrue("не охватывает" in result.finalOutcomes.single().detail)
    }

    @Test
    fun rootCheckDoesNotCoverEditsToAChildWithItsOwnTarget() = runBlocking {
        val successful = VerificationOutcome(VerificationOutcome.Automatic, true, "OK", target = "npm:build")
        val row = checkpoint(successful).copy(artifacts = ExecutionResult.Artifacts(
            changedFiles = listOf("index.ts", "nested/src/Cart.ts"),
        ))
        val result = resume(row, listOf("npm:build", "npm:nested:build"))
        assertEquals(Gate.Undetermined, result.gate)
        assertNull(result.finalOutcomes.single().passed)
    }

    @Test
    fun cancellationCleansTheCopyAndRetainsEvidence() = runBlocking {
        assertFailsWith<CancellationException> {
            execute(CheckDataSource { path, _ ->
                temporary.add(Path.of(path))
                throw CancellationException("cancelled")
            })
        }
        assertTrue(temporary.none { Files.exists(it) })
        assertEquals(ExecutionResult.Failure.Kind.Cancelled, records.last().failure?.kind)
    }

    @Test
    fun defaultRunDiscoversTheCheckByEditedPathAndPreservesVerbatimReply() = runBlocking {
        val result = execute(CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "ok") })
        assertEquals("npm:test", result.finalOutcomes.single().target)
        assertEquals(Gate.Passed, result.gate)
        assertEquals("private-worker", result.response)
        assertTrue(result.response in promptLog.last().second)
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationPlan
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forOriginalTask
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

class VerificationWorkflowTest {

    private val testThreads = SkillTestDispatchers()

    private val candidate = Hypothesis("private-name", "main-task", throughRepeatLimit = 1,
        files = mapOf("AGENTS.md" to "private-rule"))
    private var rubric = Rubric(listOf(Criterion(title = "correct", gate = 3)))
    private var supplement: (() -> String)? = null
    private val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
    private var proposal: String? = null
    private var includeSecondSource = false
    private var noFinalText = false
    private var reviewOnly = false
    private var intermediateFailure = false
    private var kotlinRepair = false
    private val trigger = "shared/src/commonMain/kotlin/ru/aequicor/uikit/components/dropdown/AuroraDropdownTrigger.kt"
    private val badLine = "                StateDescription = value"
    private val fixedLine = "                stateDescription = value"
    private val promptLog = mutableListOf<Pair<String, String>>()
    private val records = mutableListOf<ExecutionResult>()
    private val temporary = mutableSetOf<Path>()
    private val frames = mutableListOf<List<String>>()
    private val storedImages = mutableListOf<Map<String, String>>()
    private var evaluation = """{"rows":[{"id":1,"level":3,"evidence":"done"}],"regressions":[]}"""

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
        evaluation = """{"rows":[{"id":1,"level":null,"evidence":"no image"}],"regressions":[]}"""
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
        assertEquals("no image", result.evidence.single())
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

    private fun checkpoint(vararg checks: VerificationOutcome) = ExecutionResult(
        "row", candidate.id, 1, variant = candidate, outcomes = checks.toList(),
        artifacts = ExecutionResult.Artifacts(), assessmentReady = true,
    )

    private fun snapshot(row: ExecutionResult) = ExecutionSnapshot(
        Experiment("p", prompt = "main-task", hypotheses = listOf(candidate), rubric = rubric).forOriginalTask(),
        "hash", rubric = rubric, results = listOf(row), usesOriginalPrompt = true,
    )

    private suspend fun resume(row: ExecutionResult, available: List<String>? = null): ExecutionResult {
        val directory = Files.createTempDirectory("heartbeat-replay-").toRealPath()
        return try {
            val verification = VerificationInteractor(
                workspace, CheckDataSource { _, _ -> error("unexpected check on resume") },
                ProjectCheckCatalogImpl(testThreads.io), TaskCheckDataSourceImpl(testThreads.io, workspace),
            ) {}
            val runner = ExecutionInteractor(
                dao(), ScriptedAgent(directory), workspace, verification,
            ) {}
            runner.resumeAssessment(snapshot(row).copy(availableChecks = available), row, directory.toString())
                .getOrThrow()
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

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

    private suspend fun execute(
        checker: CheckDataSource,
        secondModule: Boolean = false,
        wrap: (WorkspaceDataSource.Trial) -> WorkspaceDataSource.Trial = { it },
    ): ExecutionResult {
        val root = Files.createTempDirectory("heartbeat-verification-").toRealPath()
        val directory = root.toString()
        val folder = workspace.temporary(directory)
        try {
            Files.writeString(root.resolve("task.txt"), "original")
            Files.writeString(root.resolve("package.json"), """{"scripts":{"test":"check-mock"}}""")
            if (secondModule) {
                val child = Files.createDirectory(root.resolve("orders"))
                Files.writeString(child.resolve("package.json"), """{"scripts":{"test":"check-mock"}}""")
            }
            if (kotlinRepair) {
                val wrapper = if (java.io.File.separatorChar == '\\') "gradlew.bat" else "gradlew"
                Files.writeString(root.resolve(wrapper), "")
                Files.writeString(root.resolve("settings.gradle.kts"), """include(":shared")""")
                Files.createDirectories(root.resolve(trigger).parent)
                Files.writeString(root.resolve("shared/build.gradle.kts"),
                    "plugins { alias(libs.plugins.kotlinMultiplatform) }\nkotlin { jvm() }")
            } else if (proposal != null) Files.writeString(root.resolve("Cart.ts"), "const price = 3;")
            if (includeSecondSource) Files.writeString(root.resolve("Basket.ts"), "const sku = 7;")
            val hash = workspace.fingerprint(directory)
            val retired = VerificationPlan(
                tests = "obsolete",
                task = VerificationPlan.Case("second-task", "second-secret"),
                counterexample = VerificationPlan.Case("unrelated-task", "negative-secret"),
            )
            val input = Experiment(
                "p", prompt = "main-task", writeInProject = true,
                verificationPlan = retired, hypotheses = listOf(candidate), rubric = rubric,
            ).forOriginalTask()
            val agent = ScriptedAgent(root)
            val catalog = ProjectCheckCatalogImpl(testThreads.io)
            val verification = VerificationInteractor(
                workspace, checker, catalog, TaskCheckDataSourceImpl(testThreads.io, workspace),
            ) {}
            val available = verification.availableChecks(directory).getOrThrow()
            val snapshot = ExecutionSnapshot(
                input, hash, rubric = rubric, availableChecks = available, usesOriginalPrompt = true,
                repairCompilation = proposal != null,
            )
            val runner = ExecutionInteractor(dao(), agent, workspace, verification) {}
            workspace.prepare(folder, directory, hash, transactional = true)
            try {
                val trial = workspace.variant(folder, candidate.files)
                return runner.execute(snapshot, wrap(trial), candidate, 1).getOrThrow()
            } finally {
                workspace.recover(folder, directory, hash, applied = false)
                assertEquals(hash, workspace.fingerprint(directory))
            }
        } finally {
            workspace.clean(folder)
            root.toFile().deleteRecursively()
        }
    }

    private fun dao(): ExperimentDataSource {
        val type = ExperimentDataSource::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "start" -> Unit
                "record" -> {
                    records.add(args[0] as ExecutionResult)
                    @Suppress("UNCHECKED_CAST")
                    storedImages.add(args[2] as Map<String, String>)
                    Unit
                }
                else -> error(method.name)
            }
        } as ExperimentDataSource
    }

    private inner class ScriptedAgent(private val project: Path) : AgentDataSource {

        override val engines = mapOf<String, String>()

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        override suspend fun verifyRelease(snapshot: String) = Unit

        override suspend fun discover(input: Experiment, folder: String) = error("unexpected")

        override suspend fun checkDelivery(experiment: String) = error("unexpected")

        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) =
            error("unexpected")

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
        ): Reply {
            val path = Path.of(directory)
            if (path != project) temporary.add(path)
            promptLog.add(phase to prompt.text)
            return when (phase) {
                "Оценка" -> {
                    assertFalse(Files.exists(path.resolve("AGENTS.md")))
                    assertFalse(Files.exists(path.resolve("task.txt")))
                    for (token in listOf("private-rule", "private-name", "negative-secret",
                        "second-secret", "control-output", "specific failure")) {
                        assertFalse(token in prompt.text, token)
                    }
                    frames.add(prompt.frames)
                    val text = if (frames.size == 1) evaluation else supplement?.invoke() ?: evaluation
                    Reply(
                        text, charge = ExecutionResult.Charge(0.1, "USD"),
                        compiled = false.takeIf { intermediateFailure },
                        diagnostic = "earlier attempt failed".takeIf { intermediateFailure },
                    )
                }
                "Исправление сборки" -> {
                    assertTrue(isolatedReview)
                    assertTrue(Files.list(path).use { it.findAny().isEmpty })
                    if (kotlinRepair) {
                        assertTrue("Unresolved reference 'StateDescription'" in prompt.text)
                        assertTrue("70 | $badLine" in prompt.text)
                        assertFalse(project.toString() in prompt.text)
                    } else assertTrue("Cannot find name" in prompt.text)
                    assertFalse("private-worker" in prompt.text || "private-rule" in prompt.text)
                    assertFalse(input.writeInProject)
                    assertTrue(input.attachments.isEmpty() && prompt.files.isEmpty())
                    if (proposal == "cancel") throw CancellationException("Stopped")
                    Reply(checkNotNull(proposal))
                }
                "Исполнение" -> executeWorker(path, prompt, onEdited, hasExecutionChanges)
                else -> error(phase)
            }
        }

        private suspend fun executeWorker(
            path: Path,
            prompt: PromptMessage,
            onEdited: suspend (Set<String>) -> Unit,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            assertEquals(project, path)
            assertEquals("main-task", prompt.text)
            assertTrue(prompt.contract.isEmpty())
            assertEquals("original", Files.readString(path.resolve("task.txt")))
            if (reviewOnly) return Reply("Review complete")
            if (kotlinRepair) {
                val source = path.resolve(trigger)
                val code = "package sample\nimport androidx.compose.ui.semantics.SemanticsPropertyReceiver\n" +
                    "import androidx.compose.ui.semantics.stateDescription\n" + "\n".repeat(65) +
                    "fun SemanticsPropertyReceiver.trigger(value: String) {\n$badLine\n}\n"
                Files.writeString(source, code)
                onEdited(setOf(trigger))
                val diagnostic = "e: ${source.toUri()}:70:17 Unresolved reference 'StateDescription'."
                return Reply("private-worker", compiled = false, diagnostic = diagnostic)
            }
            Files.writeString(path.resolve("task.txt"), "result")
            val edits = mutableSetOf("task.txt")
            if (proposal != null) {
                Files.writeString(path.resolve("Cart.ts"), "const price = 3;\nconst value = missing;")
                if (includeSecondSource) {
                    Files.writeString(path.resolve("Basket.ts"), "const sku = 7;\nconst item = unknownKey;")
                    edits.add("Basket.ts")
                }
                edits.add("Cart.ts")
            }
            if (Files.isDirectory(path.resolve("orders"))) {
                edits += listOf("orders/Order.ts", "Price.ts")
                Files.writeString(path.resolve("orders/Order.ts"), "order")
                Files.writeString(path.resolve("Price.ts"), "price")
            }
            onEdited(edits)
            return if (noFinalText) {
                assertTrue(checkNotNull(hasExecutionChanges).invoke())
                Reply("")
            } else Reply("private-worker")
        }
    }
}

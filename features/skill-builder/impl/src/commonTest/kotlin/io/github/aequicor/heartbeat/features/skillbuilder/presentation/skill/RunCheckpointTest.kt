package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunCheckpointTest {

    private val first = Hypothesis("first", "task", id = "h", throughRepeatLimit = 2)
    private val second = first.copy(version = 2, parentVersion = 1, files = mapOf("AGENTS.md" to "second"))
    private val ordinary = Hypothesis("ordinary", "task", id = "b")
    private val rubric = Rubric(listOf(Criterion(title = "done", gate = 3)))
    private val input = Experiment(
        "project", prompt = "task", hypotheses = listOf(first, ordinary),
        rubric = rubric, repeats = 2,
    )
    private val run = ExecutionSnapshot(input, "fingerprint", rubric = rubric, usesOriginalPrompt = true)
    private val baseline = listOf(row(null, 1), row(null, 2))

    @Test
    fun advancesAcrossBaselineRepeatsAndEnvironmentBoundaries() {
        assertEquals(RunCheckpoint(null, 1, false), run.nextCheckpoint())
        val interrupted = baseline.last().copy(restored = false)
        assertEquals(RunCheckpoint(null, 2, false), run.copy(results = listOf(baseline.first(), interrupted))
            .nextCheckpoint())
        assertEquals(RunCheckpoint(first, 1, false), run.copy(results = baseline).nextCheckpoint())
        val complete = baseline + row(first, 1) + row(first, 2)
        assertEquals(RunCheckpoint(ordinary, 1, false), run.copy(results = complete).nextCheckpoint())
        assertNull(run.copy(results = complete + row(ordinary, 1) + row(ordinary, 2)).nextCheckpoint())
    }

    @Test
    fun recoversExactProposalOrPerformsOnlyMissingRefinement() {
        val prior = baseline + row(first, 1) + row(first, 2).copy(gate = Gate.Failed)
        assertEquals(RunCheckpoint(first, 3, true), run.copy(results = prior).nextCheckpoint())
        val pending = row(second, 3).copy(restored = false)
        assertEquals(RunCheckpoint(second, 3, false), run.copy(results = prior + pending).nextCheckpoint())
        assertEquals(RunCheckpoint(second, 4, false), run.copy(results = prior + row(second, 3)).nextCheckpoint())
        assertNull(run.copy(results = prior + pending.copy(variant = second.copy(version = 8))).nextCheckpoint())
        val branch = second.copy(version = 8, refinedAfter = first.version)
        val continued = run.copy(results = prior + pending.copy(variant = branch))
        assertEquals(RunCheckpoint(branch, 3, false), continued.nextCheckpoint())
    }

    @Test
    fun perfectResultIsRetestedWithSameVersionAndNeverBypassesMissingChecks() {
        val plan = run.copy(inputs = input.copy(skipBaseline = true, repeats = 1), results = listOf(row(first, 1)))
        assertEquals(RunCheckpoint(first, 2, false), plan.nextCheckpoint())
        val twice = plan.copy(results = plan.results + row(first, 2))
        assertEquals(RunCheckpoint(ordinary, 1, false), twice.nextCheckpoint())
        val mandatory = twice.copy(availableChecks = listOf("ui:test"))
        assertEquals(RunCheckpoint(first, 3, true), mandatory.nextCheckpoint())
        val pass = VerificationOutcome(VerificationOutcome.Automatic, true, "ok")
        val checked = mandatory.copy(results = twice.results.map { it.copy(outcomes = listOf(pass)) })
        assertEquals(RunCheckpoint(ordinary, 1, false), checked.nextCheckpoint())
    }

    @Test
    fun completedLimitIsRespectedEvenAfterAFailedCheck() {
        val limited = first.copy(throughRepeatLimit = 1)
        val next = second.copy(throughRepeatLimit = 1)
        val series = run.copy(
            inputs = input.copy(hypotheses = listOf(limited), repeats = 1, skipBaseline = true),
            results = listOf(row(limited, 1).copy(gate = Gate.Failed), row(next, 2).copy(gate = Gate.Failed)),
        )
        assertNull(series.nextCheckpoint())
    }

    @Test
    fun continuationRequiresAnIdleMatchingSnapshotAndAnOrderedPrefix() {
        val state = SkillState(current = input, run = run.copy(results = baseline))
        assertTrue(state.canResumeRun)
        assertFalse(state.copy(blocked = true).canResumeRun)
        assertFalse(state.copy(busy = "Running").canResumeRun)
        assertFalse(state.copy(current = input.copy(revision = 1)).canResumeRun)
        assertFalse(state.copy(run = run.copy(usesOriginalPrompt = false)).canResumeRun)
        assertFalse(state.copy(run = run.copy(applied = listOf("h"))).canResumeRun)
        assertNull(run.copy(results = listOf(baseline.last())).nextCheckpoint())
        assertNull(run.copy(results = listOf(row(first, 1))).nextCheckpoint())
        assertNull(run.copy(results = baseline.map { it.copy(restored = false) }).nextCheckpoint())
    }

    @Test
    fun assessmentCheckpointRequiresAllChecksAndTheExactVersion() {
        val evidence = row(first, 1).copy(
            restored = false, artifacts = ExecutionResult.Artifacts(implementationDiff = "patch"),
            assessmentReady = true, pendingImages = mapOf("before.png" to "abc"),
        )
        val stopped = run.copy(availableChecks = listOf("ui:test"), results = baseline + evidence)
        assertNull(stopped.savedAssessment(first, 1))
        val outcome = VerificationOutcome(VerificationOutcome.Automatic, false, "failed")
        val ready = evidence.copy(outcomes = listOf(outcome))
        val complete = stopped.copy(results = baseline + ready)
        assertEquals(ready, complete.savedAssessment(first, 1))
        assertNull(complete.savedAssessment(second, 1))
        assertNull(complete.savedAssessment(first, 2))
        assertNull(complete.copy(results = baseline + ready.copy(assessmentReady = false)).savedAssessment(first, 1))
        assertNull(complete.copy(results = baseline + ready.copy(artifacts = null)).savedAssessment(first, 1))
    }

    @Test
    fun savedImplementationCanBeEvaluatedOnlyInTheOriginalSlot() {
        val patch = ExecutionResult.Artifacts(
            changedFiles = listOf("File.kt"), implementationDiff = "saved patch", sha256 = "digest",
        )
        val error = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "Нет ответа агента")
        val pending = ExecutionResult("run", first.id, 1, artifacts = patch, failure = error, variant = first)
        val old = run.copy(results = baseline + pending, availableChecks = listOf("gradle:test"))
        val state = SkillState(current = input, run = old)
        assertEquals(pending, old.pendingEvaluation())
        assertEquals(SkillAction.ResumeEvaluation, state.continuation?.action)
        assertNull(state.copy(current = input.copy(revision = 4)).continuation)
        assertNull(state.copy(busy = "Оценка").continuation)
        assertNull(state.copy(run = old.copy(applied = listOf(first.id))).continuation)
        assertNull(old.savedAssessment(second, 1))
        assertNull(old.savedAssessment(first, 2))
        assertNull(old.copy(results = baseline + pending.copy(variant = second)).pendingEvaluation())
        val missing = old.copy(results = baseline + pending.copy(artifacts = null))
        assertNull(missing.pendingEvaluation())
        assertEquals(SkillAction.ResumeRun, state.copy(run = missing).continuation?.action)
        assertFalse(state.copy(run = missing, blocked = true).canResumeGuardedEvaluation)
        assertTrue(state.copy(blocked = true).canResumeGuardedEvaluation)
    }

    private fun row(variant: Hypothesis?, number: Int): ExecutionResult {
        val key = variant?.id ?: "baseline"
        return ExecutionResult(
            "$key-$number", key, number, variant = variant?.takeIf { it.throughRepeatLimit != null },
            weightedScore = 100.0, evidence = listOf("ok"), scores = listOf(1.0), restored = true, gate = Gate.Passed,
            verification = ExecutionResult.Verification.Assessed,
        )
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrialAssessmentTest {

    private val rubric = Rubric(listOf(Criterion(title = "Check", gate = 3)))
    private val input = Experiment("project", rubric = rubric)
    private val evaluated = ExecutionResult(
        id = "one", environment = "baseline", number = 1, scores = listOf(1.0), levels = listOf(3),
        evidence = listOf("checked"), gate = Gate.Passed, verification = ExecutionResult.Verification.Assessed,
        restored = true,
    )

    private fun complete(row: ExecutionResult): Boolean =
        ExecutionSnapshot(input, "before", results = listOf(row), rubric = rubric).completeTrial()

    @Test
    fun completeNegativeEvaluationMayBePublished() {
        assertTrue(complete(evaluated))
        assertTrue(complete(evaluated.copy(gate = Gate.Failed, scores = listOf(0.0), levels = listOf(1))))
    }

    @Test
    fun absentScoresAndLevelsAreIncompleteEvenIfTheEvaluatorFinished() {
        assertFalse(complete(evaluated.copy(scores = emptyList())))
        assertFalse(complete(evaluated.copy(scores = listOf(null))))
        assertFalse(complete(evaluated.copy(levels = emptyList())))
        assertFalse(complete(evaluated.copy(levels = listOf(null))))
        assertFalse(complete(evaluated.copy(levels = listOf(4))))
        assertFalse(complete(evaluated.copy(scores = listOf(Double.NaN))))
    }

    @Test
    fun requiresEvidenceForEachCriterionAndAConclusiveGate() {
        assertFalse(complete(evaluated.copy(evidence = emptyList())))
        assertFalse(complete(evaluated.copy(evidence = listOf("   "))))
        assertFalse(complete(evaluated.copy(unmatchedScores = listOf(1.0))))
        assertFalse(complete(evaluated.copy(gate = Gate.Undetermined)))
        assertFalse(complete(evaluated.copy(gate = null)))
        assertFalse(complete(evaluated.copy(verification = ExecutionResult.Verification.Unavailable)))
        assertFalse(complete(evaluated.copy(assessmentReady = true)))
        assertFalse(complete(evaluated.copy(restored = false)))
    }

    @Test
    fun compilerErrorIsANegativeResultOnlyWithAZeroAndADiagnostic() {
        val failed = evaluated.copy(
            gate = Gate.Failed, verification = ExecutionResult.Verification.CompileFailed,
            scores = listOf(0.0), levels = listOf(null), evidence = listOf("Compile error at line 12"),
        )
        assertTrue(complete(failed))
        assertFalse(complete(failed.copy(gate = Gate.Passed)))
        assertFalse(complete(failed.copy(evidence = listOf(""))))
        assertFalse(complete(failed.copy(scores = listOf(null))))
        assertFalse(complete(failed.copy(scores = listOf(1.0))))
    }

    @Test
    fun throughSeriesRequiresTheActualVersionOfEachRepeat() {
        val first = Hypothesis("A", "task", throughRepeatLimit = 1)
        val next = first.copy(prompt = "revised", version = 2)
        val source = input.copy(skipBaseline = true, hypotheses = listOf(first), repeats = 2)
        val versions = listOf(first, first, next, next)
        val rows = versions.mapIndexed { index, card ->
            evaluated.copy(id = "r$index", environment = first.id, number = index + 1, variant = card)
        }
        val snapshot = ExecutionSnapshot(source, "before", results = rows, rubric = rubric)
        assertTrue(snapshot.completeTrial())
        fun changed(index: Int, variant: Hypothesis?) = snapshot.copy(
            results = rows.mapIndexed { i, row -> if (i == index) row.copy(variant = variant) else row },
        ).completeTrial()
        assertFalse(changed(0, null))
        assertFalse(changed(0, next))
        assertFalse(changed(1, next))
        assertFalse(changed(2, next.copy(id = "other")))
        assertFalse(changed(2, next.copy(version = 3)))
        assertFalse(changed(3, next.copy(selected = false)))
    }
}

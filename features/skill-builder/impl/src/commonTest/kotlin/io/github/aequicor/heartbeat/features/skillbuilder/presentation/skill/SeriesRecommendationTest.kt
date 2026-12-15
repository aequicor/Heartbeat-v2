package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.SeriesRecommendation.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SeriesRecommendationTest {

    private val criteria = Rubric(listOf(Criterion(title = "Видимость", gate = 2), Criterion(title = "Интервалы")))
    private val initial = Hypothesis("Вариант", "Задача", files = mapOf("AGENTS.md" to "A"), throughRepeatLimit = 1)
    private val revised = initial.copy(version = 2, parentVersion = 1, files = mapOf("AGENTS.md" to "B"))
    private val checks = listOf(
        TaskCheck("Основной случай", "Screen.kt", "ok", 1),
        TaskCheck("Контроль", "Screen.kt", "again", 0, counterexample = true),
    )
    private val input = Experiment(
        project = "p", prompt = "Задача", hypotheses = listOf(initial), repeats = 2,
        rubric = criteria, taskChecks = checks,
    )

    private fun result(number: Int, version: Hypothesis?, first: Int, second: Int): ExecutionResult {
        val levels = listOf(first, second)
        val scores = levels.map { (it - 1) / 2.0 }
        return ExecutionResult(
            id = "${version?.version}-$number", environment = version?.id ?: "baseline", number = number,
            restored = true, variant = version, levels = levels, scores = scores,
            weightedScore = 100 * scores.average(),
            evidence = listOf("Проверено", "Проверено"), gate = if (first < 2) Gate.Failed else Gate.Passed,
            verification = ExecutionResult.Verification.Assessed,
            artifacts = ExecutionResult.Artifacts(configurationBefore = mapOf("AGENTS.md" to "Исходное")),
            outcomes = checks.map { VerificationOutcome(it.label, true, "ok", control = it.counterexample) },
        )
    }

    private val baseline = listOf(result(1, null, 2, 1), result(2, null, 2, 1))
    private val first = listOf(result(1, initial, 2, 3), result(2, initial, 2, 3))
    private val last = listOf(result(3, revised, 3, 3), result(4, revised, 3, 3))
    private val snapshot = ExecutionSnapshot(
        input, "project", results = baseline + first + last, rubric = criteria, usesOriginalPrompt = true,
    )

    @Test
    fun makesNoChoiceDuringPartialOrBaselineOnlyRuns() {
        assertNull(snapshot.copy(results = baseline + first + last.take(1)).recommendation())
        assertNull(snapshot.copy(results = snapshot.results.map { it.copy(restored = false) }).recommendation())
        assertNull(snapshot.copy(inputs = input.copy(hypotheses = listOf()), results = baseline).recommendation())
    }

    @Test
    fun completeSeriesHasAReasonAndStillRequiresManualReview() {
        val summary = checkNotNull(snapshot.recommendation())
        assertEquals(2, summary.leader?.number)
        assertEquals(Verdict.Review, summary.verdict)
        assertEquals(75.0, summary.gain)
        assertEquals(listOf("Интервалы", "Видимость"), summary.gains)
        assertEquals(listOf(), summary.concerns)
        assertEquals(listOf(), snapshot.applied)
        assertEquals(2, summary.passed)
    }

    @Test
    fun higherMeanCannotConcealFailedChecksRegressionsOrMissingEvidenceInAnotherRepeat() {
        val changes = listOf(
            last.last().copy(regressions = listOf("Неверный переход")),
            last.last().copy(outcomes = last.last().outcomes.take(1)),
            last.last().copy(outcomes = last.last().outcomes.map { it.copy(passed = false) }),
            last.last().copy(artifacts = ExecutionResult.Artifacts(compactOmitted = true)),
            last.last().copy(gate = Gate.Failed),
            last.last().copy(verification = ExecutionResult.Verification.CompileFailed),
            last.last().copy(scores = listOf(1.0, null), weightedScore = null),
        )
        for (change in changes) {
            val run = snapshot.copy(results = baseline + first + last.first() + change)
            assertEquals(1, run.recommendation()?.leader?.number)
        }
    }

    @Test
    fun suggestsFixingMandatoryCriteriaEvenIfEveryVersionFails() {
        val run = snapshot.copy(results = baseline + (first + last).map {
            it.copy(gate = Gate.Failed, scores = listOf(0.0, 1.0), levels = listOf(1, 3), weightedScore = 50.0)
        })
        val conclusion = checkNotNull(run.recommendation())
        assertEquals(1, conclusion.leader?.number)
        assertEquals(0, conclusion.passed)
        assertEquals(Verdict.Failed, conclusion.verdict)
        assertEquals(listOf("Видимость"), conclusion.declines)
    }

    @Test
    fun neverConvertsMissingScoresToZeroOrInventsBaselineGain() {
        val rows = (first + last).map { it.copy(scores = listOf(1.0, null), weightedScore = null) }
        val summary = checkNotNull(snapshot.copy(results = baseline + rows).recommendation())
        assertNull(summary.leader)
        assertNull(summary.score)
        assertEquals(Verdict.Insufficient, summary.verdict)
        val noBase = snapshot.copy(inputs = input.copy(skipBaseline = true), results = first + last)
        assertNull(noBase.recommendation()?.gain)
        assertEquals(Verdict.CheckBaseline, noBase.recommendation()?.verdict)
    }

    @Test
    fun reportsTheMissingCounterexampleAndNeverAssumesItsSuccess() {
        val noControl = snapshot.results.map { it.copy(outcomes = it.outcomes.take(1)) }
        val summary = checkNotNull(snapshot.copy(results = noControl).recommendation())
        assertEquals(Verdict.Unconfirmed, summary.verdict)
        assertEquals(0, summary.passed)
        assertEquals(listOf(checks.last().label), summary.concerns)
    }

    @Test
    fun aggregateGainCannotConcealLossAgainstBaseline() {
        val base = baseline.map { result(it.number, null, 3, 1) }
        val series = snapshot.copy(results = base + (first + last).map {
            it.copy(levels = listOf(2, 3), scores = listOf(0.5, 1.0), weightedScore = 75.0)
        })
        val summary = checkNotNull(series.recommendation())
        assertEquals(25.0, summary.gain)
        assertEquals(listOf("Видимость"), summary.declines)
        assertEquals(0, summary.regressions)
        assertEquals(Verdict.Decline, summary.verdict)
    }

    @Test
    fun retainsBaselineWhenEquivalentAndAsksForHoldoutsWhenAbsent() {
        val equal = baseline.map { result(it.number, null, 3, 3) }
        assertEquals(Verdict.KeepBaseline, snapshot.copy(results = equal + first + last).recommendation()?.verdict)
        val unchecked = snapshot.copy(
            inputs = input.copy(taskChecks = listOf()),
            results = snapshot.results.map { it.copy(outcomes = listOf()) },
        )
        assertEquals(Verdict.CheckTransfer, unchecked.recommendation()?.verdict)
    }
}

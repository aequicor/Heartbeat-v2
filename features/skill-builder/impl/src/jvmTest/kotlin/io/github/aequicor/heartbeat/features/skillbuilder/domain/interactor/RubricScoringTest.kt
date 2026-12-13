package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RubricScoringTest {

    @Test
    fun weightedScoreMatchesTheReferenceExample() {
        val rubric = Rubric(
            listOf(
                criterion("Соответствие", weight = 2.0),
                criterion("Регрессии", weight = 4.0, gate = 4),
                criterion("Простота", weight = 1.0),
                criterion("Качество", weight = 1.0),
            ),
        )

        val result = RubricScoring.evaluate(rubric, listOf(4, 3, 4, 4))

        assertEquals(83.3333, result.weightedScore!!, 0.001)
        assertEquals(Gate.Failed, result.gate)
    }

    @Test
    fun gatePassesWhenMandatoryLevelReachesThreshold() {
        val rubric = Rubric(listOf(criterion("Регрессии", weight = 4.0, gate = 4)))

        val result = RubricScoring.evaluate(rubric, listOf(4))

        assertEquals(100.0, result.weightedScore!!, 0.001)
        assertEquals(Gate.Passed, result.gate)
    }

    @Test
    fun missingMandatoryLevelIsUndetermined() {
        val rubric = Rubric(listOf(criterion("Регрессии", weight = 4.0, gate = 4)))

        val result = RubricScoring.evaluate(rubric, listOf(null))

        assertNull(result.weightedScore)
        assertEquals(Gate.Undetermined, result.gate)
    }

    @Test
    fun confirmedFailureWinsOverMissingData() {
        val rubric = Rubric(
            listOf(
                criterion("Первый", weight = 1.0, gate = 3),
                criterion("Второй", weight = 1.0, gate = 3),
            ),
        )

        val result = RubricScoring.evaluate(rubric, listOf(1, null))

        assertEquals(Gate.Failed, result.gate)
    }

    @Test
    fun noMandatoryCriteriaAlwaysPass() {
        val rubric = Rubric(listOf(criterion("Обычный")))

        val result = RubricScoring.evaluate(rubric, listOf(1))

        assertEquals(0.0, result.weightedScore!!, 0.001)
        assertEquals(Gate.Passed, result.gate)
    }

    @Test
    fun equalWeightsGivePlainAverage() {
        val rubric = Rubric(listOf(criterion("A"), criterion("B")))

        val result = RubricScoring.evaluate(rubric, listOf(4, 1))

        assertEquals(50.0, result.weightedScore!!, 0.001)
    }

    @Test
    fun invalidLevelFailsFast() {
        val rubric = Rubric(listOf(criterion("A")))

        assertFailsWith<IllegalArgumentException> {
            RubricScoring.evaluate(rubric, listOf(5))
        }
    }

    private fun criterion(title: String, weight: Double = 1.0, gate: Int? = null): Criterion =
        Criterion(title = title, levels = listOf("a", "b", "c", "d"), weight = weight, gate = gate)
}

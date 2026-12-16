package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssessmentResponseTest {

    @Test
    fun readsLevelsForEachCriterionScale() {
        val response = AssessmentResponse(
            """{"rows":[
                {"id":1,"level":3,"evidence":"e1"},
                {"id":2,"level":2,"evidence":"e2"}
            ]}""",
            listOf(3, 4),
        )

        assertNull(response.problem)
        assertEquals(listOf(3, 2), response.levels)
        assertEquals(1.0, response.scores[0]!!, 0.001)
        assertEquals(0.3333, response.scores[1]!!, 0.001)
        assertEquals(listOf("e1", "e2"), response.evidence)
    }

    @Test
    fun legacyScoreWorksForThreeLevels() {
        val response = AssessmentResponse(
            """{"rows":[{"id":1,"score":0.5,"evidence":"e"}]}""",
            listOf(3),
        )

        assertEquals(2, response.levels.single())
        assertEquals(0.5, response.scores.single()!!, 0.001)
    }

    @Test
    fun levelOutsideScaleHasNoScore() {
        val response = AssessmentResponse(
            """{"rows":[{"id":1,"level":5,"evidence":"e"}]}""",
            listOf(3),
        )

        assertNull(response.levels.single())
        assertTrue("Недопустимый уровень" in response.evidence.single())
    }

    @Test
    fun legacyScoreIsInvalidForAnotherScale() {
        val response = AssessmentResponse(
            """{"rows":[{"id":1,"score":0.5,"evidence":"e"}]}""",
            listOf(4),
        )

        assertNull(response.levels.single())
        assertTrue("Недопустимый уровень" in response.evidence.single())
    }

    @Test
    fun extraRowsKeepTheirEvidenceWithoutAssigningAScore() {
        val response = AssessmentResponse(
            """{"rows":[{"id":1,"level":2,"evidence":"one"},{"id":2,"level":3,"evidence":"extra"}]}""",
            listOf(3),
        )

        assertNotNull(response.problem)
        assertNull(response.levels.single())
        assertEquals(listOf("one", "extra"), response.evidence)
    }

    @Test
    fun missingRowsAreAProblem() {
        val response = AssessmentResponse(
            """{"rows":[{"id":1,"level":1,"evidence":"e"}]}""",
            listOf(3, 3),
        )

        assertNotNull(response.problem)
        assertEquals(listOf<Int?>(null, null), response.levels)
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssessmentResponseTest {

    @Test
    fun mechanicalCheckDisputesAnInconsistentRowButNeverGradesOnBehalfOfTheEvaluator() {
        val rubric = Rubric(listOf(Criterion(title = "Order"), Criterion(title = "Other")))
        val checks = mapOf(1 to JsonComparison(1, "different items"))
        val progress = AssessmentProgress(rubric, comparisons = checks)
        val wrong = """{"rows":[{"id":1,"level":2,"evidence":"wrong"},{"id":2,"level":3,"evidence":"ok"}],
            "reportMarkdown":"disputed","regressions":[]}"""
        progress.include(wrong)
        assertEquals(listOf(1), progress.followUpIds)
        assertEquals(listOf(null, 3), progress.levels)
        assertTrue(progress.report.isEmpty())
        progress.include("""{"rows":[{"id":1,"level":1,"evidence":"different items"}],"regressions":[]}""")
        assertEquals(listOf(1, 3), progress.levels)
        assertNull(progress.problem)
        val failed = AssessmentProgress(rubric, comparisons = checks)
        repeat(2) { failed.include(wrong) }
        assertEquals(listOf(null, 3), failed.levels)
        assertNotNull(failed.problem)
    }

    @Test
    fun conflictingGradeRemainsUnscoredWhenCorrectionFails() {
        val progress = AssessmentProgress(Rubric(listOf(Criterion(title = "format"))))
        val answer = """{"rows":[{"id":1,"level":1,"evidence":"partial"}],
            "reportMarkdown":"## Criterion 1\nLevel: 2/3.","regressions":[]}"""
        progress.include(answer)
        assertEquals(listOf(1), progress.followUpIds)
        progress.include(answer)
        assertNull(progress.levels.single())
        assertTrue("расходятся" in assertNotNull(progress.problem))
        assertTrue(progress.report.isEmpty())
    }

    @Test
    fun onlyTheDisputedCriterionIsRequestedAgain() {
        val progress = AssessmentProgress(Rubric(listOf(Criterion(title = "A"), Criterion(title = "B"))))
        progress.include("""{"rows":[{"id":1,"level":1,"evidence":"failed"},{"id":2,"level":1,"evidence":"partial"}],
            "reportMarkdown":"## Критерий 1\nУровень 1/3.\n## Критерий 2\n**Уровень 2/3**.","regressions":[]}""")
        assertEquals(listOf(2), progress.followUpIds)
        progress.include("""{"rows":[{"id":2,"level":2,"evidence":"partial"}],"regressions":[]}""")
        assertEquals(listOf(1, 2), progress.levels)
        assertNull(progress.problem)
    }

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

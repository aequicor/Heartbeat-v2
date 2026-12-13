package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExecutionResultTest {

    @Test
    fun weightedScoreIsTheQuality() {
        val result = ExecutionResult("id", "environment", 1, weightedScore = 83.3333)

        assertEquals(83.3333, result.quality!!, 0.001)
    }

    @Test
    fun legacyScoresKeepThePlainAverage() {
        val result = ExecutionResult("id", "environment", 1, scores = listOf(0.0, 0.5, 1.0))

        assertEquals(50.0, result.quality!!, 0.001)
    }

    @Test
    fun missingWeightedScoreAndScoresHaveNoQuality() {
        val result = ExecutionResult("id", "environment", 1)

        assertNull(result.quality)
    }

    @Test
    fun compileFailureIsZeroQuality() {
        val result = ExecutionResult(
            "id",
            "environment",
            1,
            verification = ExecutionResult.Verification.CompileFailed,
        )

        assertEquals(0.0, result.quality)
    }
}

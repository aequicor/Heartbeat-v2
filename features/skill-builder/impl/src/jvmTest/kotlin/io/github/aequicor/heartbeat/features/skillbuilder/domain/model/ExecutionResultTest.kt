package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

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

    @Test
    fun failureRoundTripsAndLegacyEvidenceStaysReadable() {
        val result = ExecutionResult(
            "id",
            "environment",
            1,
            failure = ExecutionResult.Failure(
                stage = ExecutionResult.Failure.Stage.Capture,
                message = "Проверка остановлена.",
                hint = "Повторите запуск.",
                at = "12:00:00",
            ),
        )

        val decoded = Json.decodeFromString<ExecutionResult>(Json.encodeToString(result))

        assertEquals(result.failure, decoded.failure)
        assertNull(
            Json.decodeFromString<ExecutionResult>(
                """{"id":"old","environment":"baseline","number":1}""",
            ).failure,
        )
    }

    @Test
    fun legacyInterruptedEvidenceBecomesAnExplainableFailure() {
        val result = ExecutionResult(
            "id",
            "baseline",
            1,
            evidence = listOf("Проверка прервана. Доказательства неполные"),
        )

        assertTrue(result.legacyInterrupted)
        assertEquals(ExecutionResult.Failure.Kind.Interrupted, result.displayFailure?.kind)
        assertEquals(ExecutionResult.Failure.Stage.Unknown, result.displayFailure?.stage)
        assertTrue(result.displayFailure?.hint?.contains("Повторите запуск") == true)
    }
}

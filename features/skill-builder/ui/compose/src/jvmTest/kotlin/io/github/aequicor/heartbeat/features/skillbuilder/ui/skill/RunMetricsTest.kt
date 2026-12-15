package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Charge
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RunMetricsTest {

    private val row = ExecutionResult("id", "baseline", 1, restored = true, elapsedMillis = 70_000L)

    @Test
    fun incompleteChargesNeverLookLikeATotalOrZeroCost() {
        val pair = listOf(Charge(0.01, "usd"), Charge(0.02, "USD"))
        val full = listOf(row.copy(charges = pair)).reportedCost()
        assertTrue("0,03 USD" in full)
        assertFalse("известна цена" in full)
        val partial = listOf(row.copy(charges = listOf(Charge(1.0, "EUR"), Charge())), row.copy(charges = pair))
        val text = partial.reportedCost()
        assertTrue("1 EUR" in text && "0,03 USD" in text && "3 из 4" in text)
        assertTrue("не сообщил" in listOf(row).reportedCost())
    }

    @Test
    fun estimateUsesMeasuredTimeAndOnlyPlannedRepeats() {
        val run = ExecutionSnapshot(Experiment("p", repeats = 3), "hash", results = listOf(row))
        val metrics = run.executionMetrics(20_000, running = true)
        assertTrue("1 мин 30 с" in metrics.first())
        assertTrue("2 мин 0 с" in metrics[1])
        assertEquals(2, run.executionMetrics(0, running = false).size)
        assertTrue(run.copy(results = listOf()).executionMetrics(0, running = false).isEmpty())
    }
}

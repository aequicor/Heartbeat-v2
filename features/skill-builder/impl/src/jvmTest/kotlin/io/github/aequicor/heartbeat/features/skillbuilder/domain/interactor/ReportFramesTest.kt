package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReportFramesTest {

    @Test
    fun identicalScreensShareOneFrameAndKeepTheirLabelsAcrossResume() {
        val captured = VerificationInteractor.Evidence(
            outcomes = emptyList(),
            images = linkedMapOf("a.png" to "listing", "b.png" to "listing", "c.png" to "details"),
            captions = mapOf("a.png" to "Recent items", "b.png" to "Filter", "c.png" to "Details"),
        )
        val stored = captured.distinctFrames()
        assertEquals(stored, stored.distinctFrames())
        assertEquals(listOf("a.png", "c.png"), stored.images.keys.toList())
        val report = ExecutionResult("id", "baseline", 1).withEvidence(stored.images, stored.captions, 42)
        assertTrue("![Recent items · Filter](a.png)" in report.reportMarkdown)
        assertTrue("![Details](c.png)" in report.reportMarkdown)
        assertEquals(2, report.reportMarkdown.lines().count { it.startsWith("![") })
    }

    @Test
    fun repeatedFramesDoNotDisplaceOtherStatesAndExtraCaptionsSurviveTheLimit() {
        val images = (0..10).associate { "$it.png" to if (it <= 3 || it == 10) "same" else "unique-$it" }
        val result = VerificationInteractor.Evidence(emptyList(), images, images.keys.associateWith { it })
            .distinctFrames()
        assertEquals(6, result.images.size)
        assertTrue("8.png" in result.images)
        assertTrue("10.png" in result.captions.getValue("0.png"))
    }
}

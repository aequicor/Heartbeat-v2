package io.github.aequicor.heartbeat.designsystem.sandbox

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Mode selection and diagnostics of the golden-image check (HB-DS-040). */
class GoldenImageTest {

    @Test
    fun pixelShareIsFormattedAsAPercentageOnce() {
        assertEquals("0.05%", formatPercent(0.0005))
        assertEquals("1.00%", formatPercent(0.01))
        assertEquals("100.00%", formatPercent(1.0))
    }

    @Test
    fun defaultModeComparesOnTheReferencePlatformOnly() {
        assertTrue(GoldenImage.comparesPixels(null, "Windows 11"))
        assertTrue(GoldenImage.comparesPixels("", "Windows Server 2025"))
        assertFalse(GoldenImage.comparesPixels(null, "Mac OS X"))
        assertFalse(GoldenImage.comparesPixels("", "Linux"))
    }

    @Test
    fun explicitModeOverridesTheHostDefault() {
        assertTrue(GoldenImage.comparesPixels("compare", "Mac OS X"))
        assertFalse(GoldenImage.comparesPixels("render", "Windows Server 2025"))
    }
}

package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class HbProgressTest {

    @Test
    fun accentStaysVisibleAndMovesContinuouslyAcrossBothEndpoints() = runDesktopComposeUiTest(260, 90) {
        var accent = 0
        mainClock.autoAdvance = false
        setContent {
            progressScene(HbMotionPreference.Full, onAccent = { accent = it }) {
                progress("ltr")
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    progress("rtl")
                }
            }
        }

        val frames = List(147) {
            mainClock.advanceTimeByFrame()
            Frame(mainClock.currentTime, ink("ltr", accent), ink("rtl", accent))
        }
        val maxX = frames.maxOf { it.ltr.first }
        val minX = frames.minOf { it.ltr.first }
        assertTrue(maxX - minX >= 162, "The segment must travel to both ends")

        val jumps = frames.zipWithNext().map { (a, b) -> abs(b.ltr.first - a.ltr.first) }
        val largestJump = jumps.max()
        val largestJumpAt = frames[jumps.indexOf(largestJump) + 1].time
        assertTrue(largestJump <= 6, "Segment jumped ${largestJump}px at ${largestJumpAt}ms")
        val reversal = frames.indexOfFirst { it.ltr.first == maxX }
        assertTrue(reversal in 62..73, "Expected first turnaround near 1.08 seconds: frame $reversal")
        assertMonotonic(frames.subList(0, reversal + 1), 1)
        val returnStart = frames.indexOfFirst { it.time >= frames.first().time + 2160 }
        assertEquals(minX, frames[returnStart].ltr.first, "The second turnaround should reach the other end")
        assertMonotonic(frames.subList(reversal, returnStart + 1), -1)
        assertMonotonic(frames.subList(returnStart, frames.size), 1)
        listOf(reversal, returnStart).forEach { index ->
            assertTrue(frames.subList(index - 1, index + 3).zipWithNext().all { (a, b) ->
                abs(a.ltr.first - b.ltr.first) <= 1
            }, "The segment eases through each turnaround")
        }

        for (frame in frames) {
            assertTrue(abs(frame.ltr.first + frame.rtl.last - 239) <= 1, "RTL mirror changed at $frame")
            assertTrue(abs(frame.ltr.last + frame.rtl.first - 239) <= 1, "RTL mirror changed at $frame")
            assertTrue(frame.ltr.count() in 69..72 && frame.rtl.count() in 69..72, "Segment clipped at $frame")
        }
    }

    @Test
    fun reducedAndDeterminateStayStaticWithCorrectDirectionAndSemantics() = runDesktopComposeUiTest(260, 90) {
        var accent = 0
        mainClock.autoAdvance = false
        setContent {
            progressScene(HbMotionPreference.Reduced, onAccent = { accent = it }) {
                progress("ltr")
                progress("determinate ltr", 0.42f)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    progress("rtl")
                    progress("determinate rtl", 0.42f)
                }
            }
        }
        mainClock.advanceTimeByFrame()
        val tags = listOf("ltr", "rtl", "determinate ltr", "determinate rtl")
        val baseline = tags.map { ink(it, accent) }
        mainClock.advanceTimeBy(2352)
        assertEquals(baseline, tags.map { ink(it, accent) })
        assertTrue(baseline[0].first <= 1)
        assertTrue(baseline[1].last >= 238)
        assertTrue(baseline[2].first <= 1)
        assertTrue(baseline[3].last >= 238)
        assertTrue(baseline[2].count() in 99..101)
        assertTrue(baseline[3].count() in 99..101)
        assertHasRange("rtl", ProgressBarRangeInfo.Indeterminate)
        assertHasRange("determinate rtl", ProgressBarRangeInfo(0.42f, 0f..1f))
    }

    @Composable
    private fun progressScene(
        motion: HbMotionPreference,
        onAccent: (Int) -> Unit,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(LocalDensity provides Density(1f), LocalLayoutDirection provides LayoutDirection.Ltr) {
            HbTheme(appearance = HbAppearance.Light, motion = motion) {
                val accent = HbTheme.colors.accent.brand.toArgb()
                SideEffect { onAccent(accent) }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    content()
                }
            }
        }
    }

    @Composable
    private fun progress(tag: String, fraction: Float? = null) {
        HbProgress(Modifier.width(240.dp).testTag(tag), progress = fraction)
    }

    private fun ComposeUiTest.assertHasRange(tag: String, range: ProgressBarRangeInfo) {
        val matchesRange = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, range)
        onNode(hasAnyAncestor(hasTestTag(tag)) and matchesRange).assertExists()
    }

    private fun ComposeUiTest.ink(tag: String, accent: Int): IntRange {
        val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
        val ink = (0 until pixels.width).filter { x ->
            (0 until pixels.height).any { y -> pixels[x, y].toArgb() == accent }
        }
        return assertNotNull(ink.firstOrNull(), "$tag vanished")..ink.last()
    }

    private fun assertMonotonic(frames: List<Frame>, direction: Int) {
        assertTrue(frames.zipWithNext().all { (a, b) -> (b.ltr.first - a.ltr.first) * direction >= 0 })
    }

    private data class Frame(val time: Long, val ltr: IntRange, val rtl: IntRange)
}

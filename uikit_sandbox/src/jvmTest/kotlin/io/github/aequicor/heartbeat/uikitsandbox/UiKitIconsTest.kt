package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.resources.Res
import io.github.aequicor.heartbeat.designsystem.resources.ic_lucide_shield_alert
import io.github.aequicor.heartbeat.designsystem.resources.ic_search
import io.github.aequicor.heartbeat.designsystem.resources.ic_terminal
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.compose.resources.painterResource

@OptIn(ExperimentalTestApi::class)
class UiKitIconsTest {

    @Test
    fun semanticGlyphsRenderTheirOwnBundledAssetAtEveryPreviewSize() = runDesktopComposeUiTest(240, 320) {
        val glyphs = mapOf(
            HbIconGlyph.Search to Res.drawable.ic_search,
            HbIconGlyph.Terminal to Res.drawable.ic_terminal,
            HbIconGlyph.ShieldAlert to Res.drawable.ic_lucide_shield_alert,
        )
        val sizes = listOf(KitMetrics.IconSmall, KitMetrics.IconMedium, KitMetrics.IconLarge)
        setContent {
            HbTheme {
                val tint = HbTheme.colors.selection.indicator
                Column {
                    for ((glyph, asset) in glyphs) {
                        for (size in sizes) {
                            Row {
                                HbIcon(glyph, Modifier.testTag("$glyph-$size"), tint, size)
                                Image(
                                    painter = painterResource(asset),
                                    contentDescription = null,
                                    modifier = Modifier.size(size).testTag("asset-$glyph-$size"),
                                    colorFilter = ColorFilter.tint(tint),
                                )
                            }
                        }
                    }
                }
            }
        }

        for (glyph in glyphs.keys) {
            for (size in sizes) {
                val tag = "$glyph-$size"
                val icon = onNodeWithTag(tag).assertWidthIsEqualTo(size).assertHeightIsEqualTo(size)
                val actual = icon.captureToImage().toPixelMap()
                val expected = onNodeWithTag("asset-$tag").captureToImage().toPixelMap()
                val colors = mutableSetOf<Int>()
                for (x in 0 until actual.width) {
                    for (y in 0 until actual.height) {
                        colors += actual[x, y].toArgb()
                        assertEquals(expected[x, y].toArgb(), actual[x, y].toArgb(), "$tag ($x, $y)")
                    }
                }
                assertTrue(colors.size > 1, "Blank icon $tag")
            }
        }
    }
}

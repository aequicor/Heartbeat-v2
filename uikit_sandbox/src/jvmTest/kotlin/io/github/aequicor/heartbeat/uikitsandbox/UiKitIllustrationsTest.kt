package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.uikitsandbox.kit.ApprovalSealIllustration
import io.github.aequicor.heartbeat.uikitsandbox.kit.EmptyWorkspaceIllustration
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class UiKitIllustrationsTest {

    @Test
    fun illustrationsUseThemeColorsAndOptInDescriptionsWithoutResizing() = runDesktopComposeUiTest(540, 280) {
        var dark by mutableStateOf(false)
        setContent {
            HbTheme(appearance = if (dark) HbAppearance.Dark else HbAppearance.Light) {
                Row {
                    EmptyWorkspaceIllustration(Modifier.testTag("workspace"), if (dark) "Нет проектов" else null)
                    ApprovalSealIllustration(Modifier.testTag("seal"), if (dark) "Нет запросов" else null)
                }
            }
        }

        fun palette(tag: String): Set<Int> {
            val node = onNodeWithTag(tag)
            node.assertWidthIsEqualTo(KitMetrics.IllustrationSize).assertHeightIsEqualTo(KitMetrics.IllustrationSize)
            val pixels = node.captureToImage().toPixelMap()
            val colors = mutableSetOf<Int>()
            for (x in 0 until pixels.width) {
                for (y in 0 until pixels.height) colors += pixels[x, y].toArgb()
            }
            assertTrue(colors.size > 1, "Blank illustration $tag")
            return colors
        }

        val descriptions = mapOf("workspace" to "Нет проектов", "seal" to "Нет запросов")
        val light = descriptions.keys.associateWith { tag ->
            onNodeWithTag(tag).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            palette(tag)
        }
        assertNotEquals(light.getValue("workspace"), light.getValue("seal"))
        runOnIdle { dark = true }
        for ((tag, description) in descriptions) {
            onNodeWithTag(tag).assert(hasContentDescription(description))
            assertNotEquals(light.getValue(tag), palette(tag), tag)
        }
    }
}

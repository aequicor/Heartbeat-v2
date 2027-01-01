package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.uikitsandbox.harness.UiKitCapture
import io.github.aequicor.heartbeat.uikitsandbox.harness.UiKitCaptureOptions
import io.github.aequicor.heartbeat.uikitsandbox.preview.UiKitPreviewHost
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalTestApi::class)
class UiKitPreviewInteractionColorTest {

    private val card = requireNotNull(UiKitRegistryLoader.loadFromClasspath().entry("tool-call-card"))

    @Test
    fun capturedHoverAndPressChangeCardFillWithoutTintingCanvas() {
        val options = UiKitCaptureOptions(id = card.id, width = 1000, output = Path.of("build"))
        fun capture(state: String) =
            ImageIO.read(UiKitCapture.renderEntry(card, state, options).inputStream())

        val idle = capture("default")
        for (mode in listOf("hover", "press")) {
            val image = capture(mode)
            // Sample the empty middle of the wide header, away from the left labels and right badge.
            val x = image.width / 2
            assertNotEquals(idle.getRGB(x, 48), image.getRGB(x, 48), mode)
            assertEquals(idle.getRGB(x, 8), image.getRGB(x, 8), mode)
            assertEquals(idle.getRGB(x, image.height - 8), image.getRGB(x, image.height - 8), mode)
        }
    }

    @Test
    fun changingScenarioLeavesTheNeighbourAtRestInBothThemes() = runDesktopComposeUiTest(1000, 660) {
        var appearance by mutableStateOf(HbAppearance.Light)
        var scenario by mutableStateOf("default")
        setContent {
            HbTheme(appearance = appearance) {
                Column {
                    UiKitPreviewHost(card, scenario, card.initialParams, Modifier.testTag("active"))
                    UiKitPreviewHost(card, "default", card.initialParams, Modifier.testTag("neighbour"))
                }
            }
        }

        fun fill(tag: String): Int {
            val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
            return pixels[pixels.width / 2, 24].toArgb()
        }

        for (theme in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            runOnIdle { appearance = theme }
            val resting = fill("neighbour")
            assertEquals(resting, fill("active"))
            for (mode in listOf("hover", "press")) {
                runOnIdle { scenario = mode }
                assertNotEquals(resting, fill("active"), "$theme $mode")
                assertEquals(resting, fill("neighbour"), "$theme $mode")
                runOnIdle { scenario = "default" }
                assertEquals(resting, fill("active"), "$theme after $mode")
            }
        }
    }
}

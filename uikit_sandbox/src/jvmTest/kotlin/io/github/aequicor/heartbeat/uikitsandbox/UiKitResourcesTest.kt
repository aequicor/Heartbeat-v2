package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.preview.UiKitPreviewHost
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import java.awt.Font
import java.io.File
import javax.imageio.ImageIO
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class UiKitResourcesTest {

    private val registry = UiKitRegistryLoader.loadFromClasspath()

    private fun resource(id: String, suffix: String): File {
        val entry = requireNotNull(registry.entry(id))
        val path = entry.files.single { it.endsWith(suffix) }
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .first { it.resolve("uikit_sandbox/registry/uikit.yaml").isFile }
        return root.resolve(path)
    }

    @Test
    fun golosCoversThePreviewAlphabetAndIsDistributedWithItsNotice() = runDesktopComposeUiTest(680, 240) {
        val entry = requireNotNull(registry.entry("resource-golos-text"))
        val sample = "0123456789 · 128 000 токенов · Æ æ Ë ë Ё ё"
        val font = Font.createFont(Font.TRUETYPE_FONT, resource(entry.id, "golos_text.ttf"))
        assertEquals(-1, font.canDisplayUpTo(sample))
        assertTrue(resource(entry.id, "golos-text-ofl.txt").readText().contains("SIL OPEN FONT LICENSE Version 1.1"))
        setContent { HbTheme { UiKitPreviewHost(entry, entry.defaultState, entry.initialParams) } }
        onNodeWithText("Golos Text · Heartbeat Lab").assertIsDisplayed()
        onNodeWithText(sample).assertIsDisplayed()
    }

    @Test
    fun logoPreviewRendersTheNamedImageAndBothBrandAssetsDecode() = runDesktopComposeUiTest(400, 220) {
        val entry = requireNotNull(registry.entry("resource-heartbeat-logo"))
        for (asset in listOf("heartbeat_lab_logo.png", "heartbeat_lab_mark.png")) {
            val image = assertNotNull(ImageIO.read(resource(entry.id, asset)))
            assertTrue(image.width > 0 && image.height > 0, asset)
        }
        var appearance by mutableStateOf(HbAppearance.Light)
        setContent {
            HbTheme(appearance = appearance) { UiKitPreviewHost(entry, entry.defaultState, entry.initialParams) }
        }
        for (theme in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            runOnIdle { appearance = theme }
            val logo = onNodeWithContentDescription("Heartbeat Lab")
            logo.assertWidthIsEqualTo(KitMetrics.LogoWidth).assertHeightIsEqualTo(KitMetrics.LogoHeight)
            val pixels = logo.captureToImage().toPixelMap()
            // Sample the fixed dark wordmark separately from the much lighter LAB emblem on the right.
            val paper = pixels[0, 0].luminance()
            val ink = (0 until pixels.width / 2).minOf { x ->
                (0 until pixels.height).minOf { y -> pixels[x, y].luminance() }
            }
            assertTrue((paper + 0.05f) / (ink + 0.05f) >= 4.5f, "Unreadable wordmark in $theme")
        }
    }

    @Test
    fun stringBundlePreviewResolvesOneCompleteLanguageAndKeepsFormatSlots() = runDesktopComposeUiTest(540, 360) {
        val entry = requireNotNull(registry.entry("resource-string-bundle"))
        fun translations(folder: String): Map<String, String> {
            val xml = resource(entry.id, "/$folder/strings.xml")
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml)
            val rows = document.getElementsByTagName("string")
            return (0 until rows.length).associate { i ->
                val row = rows.item(i)
                row.attributes.getNamedItem("name").nodeValue to row.textContent
            }
        }

        val ru = translations("values")
        val en = translations("values-en")
        assertEquals(ru.keys, en.keys)
        val slots = Regex("%[0-9]+[$][ds]")
        for ((key, text) in ru) {
            assertTrue(text.isNotBlank() && en.getValue(key).isNotBlank(), key)
            assertEquals(
                slots.findAll(text).map { it.value }.sorted().toList(),
                slots.findAll(en.getValue(key)).map { it.value }.sorted().toList(),
                key,
            )
        }
        setContent { HbTheme { UiKitPreviewHost(entry, entry.defaultState, entry.initialParams) } }
        val english = onAllNodesWithText(en.getValue("hb_busy")).fetchSemanticsNodes().isNotEmpty()
        val language = if (english) en else ru
        for (key in listOf("hb_busy", "hb_expand", "hb_collapse", "hb_no_options")) {
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(key).assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(layouts))
            }
            assertEquals(1, layouts.single().lineCount, key)
            onNodeWithText(language.getValue(key)).assertIsDisplayed()
        }
    }
}

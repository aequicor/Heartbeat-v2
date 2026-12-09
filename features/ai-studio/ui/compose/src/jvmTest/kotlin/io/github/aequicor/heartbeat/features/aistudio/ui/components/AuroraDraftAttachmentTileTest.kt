package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageAttachment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class AuroraDraftAttachmentTileTest {

    @Test
    fun composerTileShowsTheOriginalInsteadOfAStaleStoredThumbnail() = runDesktopComposeUiTest(1000, 400) {
        val file = File(
            id = "att-1", name = "clipboard-1.png", kind = "Изображение", content = "",
            image = ImageAttachment("image/png", Base64.encode(solidPng(0xFF3060C8.toInt()))),
            mimeType = "image/png", base64Encoded = false,
            managedCopyPath = "00000000-0000-0000-0000-000000000000/drafts/d-1/clipboard-1/clipboard-1.png",
            sourceSizeBytes = 9_300L,
        )
        setContent {
            CompositionLocalProvider(
                LocalDraftAttachmentImageLoader provides DraftAttachmentImageLoader { draft ->
                    withContext(Dispatchers.IO) {
                        Result.success(
                            draft.copy(content = Base64.encode(solidPng(0xFFC83030.toInt())), base64Encoded = true),
                        )
                    }
                },
            ) {
                HbTheme {
                    AuroraDraftAttachments(listOf(file), touch = false, onEdit = {}, onAction = {})
                }
            }
        }
        val chip = onNode(hasContentDescription("Редактировать clipboard-1.png"))
        waitUntil(timeoutMillis = 5_000) {
            runCatching {
                val pixels = chip.captureToImage().toPixelMap()
                pixels.count { it.red > 0.6f && it.green < 0.4f } > 100 &&
                    pixels.count { it.blue > 0.6f && it.red < 0.4f } == 0
            }.getOrDefault(false)
        }
        val pixels = chip.captureToImage().toPixelMap()
        assertTrue(pixels.count { it.blue > 0.6f && it.red < 0.4f } == 0, "the stale blue thumbnail must be gone")
        assertTrue(pixels.count { it.red > 0.6f && it.green < 0.4f } > 100, "the red original must fill the tile")
    }

    private fun PixelMap.count(predicate: (Color) -> Boolean): Int =
        (0 until width).sumOf { x -> (0 until height).count { y -> predicate(this[x, y]) } }

    private fun solidPng(color: Int): ByteArray {
        val image = BufferedImage(96, 96, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until 96) for (y in 0 until 96) image.setRGB(x, y, color)
        ByteArrayOutputStream().use {
            check(ImageIO.write(image, "png", it))
            return it.toByteArray()
        }
    }
}

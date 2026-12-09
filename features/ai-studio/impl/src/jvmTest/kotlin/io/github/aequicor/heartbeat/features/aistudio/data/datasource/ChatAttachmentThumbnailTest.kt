package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatPng
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue

internal class ChatAttachmentThumbnailTest {

    @Test
    fun fineDetailThumbnailAveragesInsteadOfDecimatingColumns() = runTest {
        val directory = Files.createTempDirectory("heartbeat-thumbnail-test")
        try {
            val source = ChatAttachmentDataSourceImpl(directory.toString(), Dispatchers.IO)
            val thumbnail = checkNotNull(source.imageThumbnail(stripedPng(), ChatImage.Png, ChatImage.ThumbnailSize))
            ChatPng.validate(thumbnail, thumbnail = true)
            val decoded = checkNotNull(ImageIO.read(ByteArrayInputStream(thumbnail)))
            val values = (0 until decoded.width).flatMap { x ->
                (0 until decoded.height).map { y -> decoded.getRGB(x, y) and 0xff }
            }
            val averaged = values.count { it in 40..215 }
            assertTrue(
                averaged >= values.size * 0.8,
                "one-pixel stripes must average to gray instead of staying pure black and white: " +
                    "averaged=$averaged of ${values.size}",
            )
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun stripedPng(): ByteArray {
        val image = BufferedImage(640, 143, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until 640) {
            val color = if (x % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            for (y in 0 until 143) image.setRGB(x, y, color)
        }
        ByteArrayOutputStream().use {
            check(ImageIO.write(image, "png", it))
            return it.toByteArray()
        }
    }
}

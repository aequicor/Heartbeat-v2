package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.Base64
import javax.imageio.ImageIO

private const val MaxBytes = 8 * 1024 * 1024
private const val MaxPixels = 16 * 1024 * 1024L

internal fun readChatImage(file: File): String {
    val path = file.toPath()
    require(Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1..MaxBytes.toLong())
    return Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
        ImageIO.createImageInputStream(input).use { stream ->
            val reader = ImageIO.getImageReaders(stream).next()
            try {
                reader.input = stream
                require(reader.getWidth(0).toLong() * reader.getHeight(0) <= MaxPixels)
                encodeChatImage(reader.read(0))
            } finally {
                reader.dispose()
            }
        }
    }
}

internal fun encodeChatImage(image: Image): String {
    val width = image.getWidth(null)
    val height = image.getHeight(null)
    require(width > 0 && height > 0 && width.toLong() * height <= MaxPixels)
    val bitmap = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val graphics = bitmap.createGraphics()
    try {
        check(graphics.drawImage(image, 0, 0, null))
    } finally {
        graphics.dispose()
    }
    val stream = ByteArrayOutputStream()
    check(ImageIO.write(bitmap, "png", stream) && stream.size() <= MaxBytes)
    return Base64.getEncoder().encodeToString(stream.toByteArray())
}

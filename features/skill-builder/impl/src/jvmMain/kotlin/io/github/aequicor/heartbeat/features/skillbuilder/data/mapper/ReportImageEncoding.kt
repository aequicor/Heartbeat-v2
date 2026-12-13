package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import java.util.Base64
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

private const val MaxPixels = 16L * 1024 * 1024
private const val MaxDimension = 8192

/** Validate dimensions before allocation. Store decoded pixels without metadata, paths or active content. */
internal fun ByteArray.toReportPng(): String = Data.makeFromBytes(this).use { data ->
    Codec.makeFromData(data).use { codec ->
        require(codec.width in 1..MaxDimension && codec.height in 1..MaxDimension)
        require(codec.width.toLong() * codec.height <= MaxPixels)
        Bitmap().use { bitmap ->
            check(bitmap.allocPixels(ImageInfo.makeN32Premul(codec.width, codec.height)))
            codec.readPixels(bitmap)
            bitmap.toReportPng()
        }
    }
}

private fun Bitmap.toReportPng(): String = Image.makeFromBitmap(this).use { image ->
    requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { png ->
        Base64.getEncoder().encodeToString(png.bytes)
    }
}

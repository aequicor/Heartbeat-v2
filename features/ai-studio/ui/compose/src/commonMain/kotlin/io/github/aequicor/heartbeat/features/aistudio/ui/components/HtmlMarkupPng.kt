package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditAnnotation
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.drawAnnotation

internal fun renderHtmlMarkup(
    page: ImageBitmap,
    strokes: List<ImageEditAnnotation>,
    target: IntSize,
    strokeScale: Float = 1f,
): ImageBitmap {
    val result = ImageBitmap(target.width, target.height)
    val source = IntSize(page.width, page.height)
    CanvasDrawScope().draw(
        Density(1f), LayoutDirection.Ltr, Canvas(result), Size(target.width.toFloat(), target.height.toFloat()),
    ) {
        drawImage(page, srcSize = source, dstSize = target, filterQuality = FilterQuality.Medium)
        scale(target.width * strokeScale / source.width, target.height * strokeScale / source.height, Offset.Zero) {
            strokes.forEach { drawAnnotation(it) }
        }
    }
    return result
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditAnnotation
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

internal class HtmlMarkupPngTest {

    @Test
    fun exportsTheCompleteRetinaPageAndStrokeAtTheSelectedViewportSize() {
        for (mode in listOf(HtmlViewportMode.Phone, HtmlViewportMode.Tablet, HtmlViewportMode.Desktop)) {
            val viewport = htmlViewportSize(mode, null, IntSize(1200, 760))
            val source = ImageBitmap(viewport.width * 2, viewport.height * 2)
            CanvasDrawScope().draw(
                Density(1f), LayoutDirection.Ltr, Canvas(source), Size(source.width.toFloat(), source.height.toFloat()),
            ) {
                drawRect(Color.White)
                drawRect(Color.Green, Offset(size.width - 60, 0f), Size(60f, size.height))
                drawRect(Color.Blue, Offset(0f, size.height - 60), Size(60f, 60f))
            }
            val stroke = ImageEditAnnotation.Brush(
                listOf(Offset(source.width - 160f, source.height - 90f), Offset(source.width - 80f, source.height - 90f)),
                Color.Red,
                width = 12f,
            )

            val bytes = renderHtmlMarkup(source, listOf(stroke), viewport).encodeAttachmentPng()
            val png = assertNotNull(ImageIO.read(ByteArrayInputStream(bytes)))
            assertEquals(viewport.width, png.width, mode.label)
            assertEquals(viewport.height, png.height, mode.label)
            assertEquals(Color.White.toArgb(), png.getRGB(10, 10), mode.label)
            assertEquals(Color.Green.toArgb(), png.getRGB(png.width - 6, png.height - 6), mode.label)
            assertEquals(Color.Blue.toArgb(), png.getRGB(6, png.height - 6), mode.label)
            assertEquals(Color.Red.toArgb(), png.getRGB(png.width - 58, png.height - 45), mode.label)
        }
    }
}

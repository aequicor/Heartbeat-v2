package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout

internal fun Modifier.composerCodeSurfaces(
    layoutProvider: () -> TextLayoutResult?,
    ranges: List<TextRange>,
    scrollProvider: () -> Float,
): Modifier = drawBehind {
    val layout = layoutProvider() ?: return@drawBehind
    val scroll = scrollProvider()
    val firstOffset = layout.getLineStart(layout.getLineForVerticalPosition(scroll))
    val lastOffset = layout.getLineEnd(layout.getLineForVerticalPosition(scroll + size.height))
    val firstRange = ranges.binarySearch { range -> if (range.end < firstOffset) -1 else 1 }.inv()
    clipRect {
        for (index in firstRange until ranges.size) {
            val range = ranges[index]
            if (range.start >= lastOffset) break
            val top = layout.getLineTop(layout.getLineForOffset(range.start)) - scroll
            val lastChar = range.end - 1
            // A retained trailing newline starts an intentional empty code line, even at EOF.
            val lastOffset = if (layout.layoutInput.text[lastChar] == '\n') range.end else lastChar
            val bottom = layout.getLineBottom(layout.getLineForOffset(lastOffset)) - scroll
            if (bottom > 0f && top < size.height) {
                drawRoundRect(
                    HbAuroraColors.WorkHover, Offset(0f, top), Size(size.width, bottom - top),
                    CornerRadius(HbAuroraLayout.SmallRadius.toPx()),
                )
            }
        }
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.ResolvedTextDirection

internal fun TextRange.needsComposerSelection(text: String, surfaces: List<ComposerCodeSurface>): Boolean =
    !collapsed && (text.indexOf('\n', min) in min until max || surfaces.any { intersects(it.range) })

/** Keep Compose's glyph path and selection handles, but exclude the space reserved for code cards. */
internal fun Modifier.composerSelection(
    layoutProvider: () -> TextLayoutResult?,
    selection: TextRange?,
    surfaces: List<ComposerCodeSurface>,
    geometry: ComposerMarkdownGeometry,
    color: Color,
    scrollProvider: () -> Float,
): Modifier = if (selection == null) this else drawWithCache {
    val layout = layoutProvider()
    val path = layout?.selectedTextPath(selection, surfaces, geometry)
    val mask = layout?.selectionMask(selection, surfaces, geometry)
    onDrawBehind {
        if (path != null && mask != null) {
            clipRect {
                translate(top = -scrollProvider()) {
                    clipPath(mask) { drawPath(path, color) }
                }
            }
        }
    }
}

// Desktop gives LF a zero-width selection path. Add a single text cell for a hard
// break only, leaving word wraps, the code gutter and the source offsets untouched.
private fun TextLayoutResult.selectedTextPath(
    selection: TextRange,
    surfaces: List<ComposerCodeSurface>,
    geometry: ComposerMarkdownGeometry,
): Path {
    val path = getPathForRange(selection.min, selection.max)
    val text = layoutInput.text.text
    var index = 0
    var offset = text.indexOf('\n', selection.min)
    while (offset in selection.min until selection.max) {
        val start = if (text.getOrNull(offset - 1) == '\r') offset - 1 else offset
        // Some platforms already give CRLF (or LF) a visible box.
        if (getPathForRange(start, offset + 1).getBounds().width == 0f) {
            while (index < surfaces.size && surfaces[index].range.end <= start) index++
            val card = surfaces.getOrNull(index)
            val code = card != null && start >= card.bodyStart
            val width = if (code) geometry.codeCellWidth else geometry.spaceWidth
            val cursor = getCursorRect(start)
            val rtl = getParagraphDirection(start) == ResolvedTextDirection.Rtl
            val left = if (rtl) cursor.left - width else cursor.left
            path.addRect(Rect(left, cursor.top, left + width, cursor.bottom))
        }
        offset = text.indexOf('\n', offset + 1)
    }
    return path
}

private fun TextLayoutResult.selectionMask(
    selection: TextRange,
    surfaces: List<ComposerCodeSurface>,
    geometry: ComposerMarkdownGeometry,
): Path {
    val mask = Path()
    val first = getLineForOffset(selection.min)
    val last = getLineForOffset(selection.max - 1)
    var index = 0
    for (line in first..last) {
        val start = getLineStart(line)
        while (index < surfaces.size && surfaces[index].range.end <= start) index++
        val card = surfaces.getOrNull(index)?.takeIf { start >= it.range.start }
        val caret = if (card != null && card.hasHeader && start < card.bodyStart) {
            geometry.headerCaret(this, start)
        } else geometry.textCaret(this, start)
        val left = if (card == null) 0f else getLineLeft(line)
        mask.addRect(Rect(left, caret.top, size.width.toFloat(), caret.bottom))
    }
    return mask
}

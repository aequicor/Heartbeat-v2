package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

internal enum class ComposerDivider { Quote, Rule }

internal fun ReplyBlock.Quote.quoteDecorations(
    source: String,
    geometry: ComposerMarkdownGeometry?,
    out: MutableList<MarkdownDecoration>,
) {
    val gap = geometry?.markerGap("", Layout.ContentInset)
    var start = id
    while (start < source.length) {
        while (source.getOrNull(start) == ' ') start++
        if (source.getOrNull(start) != '>') break
        val end = if (source.getOrNull(start + 1) == ' ') start + 2 else start + 1
        out += MarkdownDecoration(
            construct = start until end,
            text = " ",
            style = gap,
            reveal = start until end,
            divider = ComposerDivider.Quote,
        )
        start = source.afterLine(start)
    }
}

internal fun ReplyBlock.Rule.ruleDecoration(source: String): MarkdownDecoration {
    val end = source.indexOf('\n', id).let { if (it < 0) source.length else it }
    val markerEnd = if (source.getOrNull(end - 1) == '\r') end - 1 else end
    return MarkdownDecoration(id until markerEnd, " ", reveal = id..end, divider = ComposerDivider.Rule)
}

@Composable
internal fun Modifier.composerDividers(
    layoutProvider: () -> TextLayoutResult?,
    dividers: List<Pair<Int, ComposerDivider>>,
    scrollProvider: () -> Float,
): Modifier {
    val dividerColor = Colors.current.MessageDivider
    return if (dividers.isEmpty()) this else drawBehind {
    val layout = layoutProvider() ?: return@drawBehind
    val scroll = scrollProvider()
    val stroke = Layout.Stroke.toPx().coerceAtLeast(1f)
    clipRect {
        for ((offset, divider) in dividers) {
            val line = layout.getLineForOffset(offset)
            val top = layout.getLineTop(line) - scroll
            val bottom = layout.getLineBottom(line) - scroll
            when (divider) {
                ComposerDivider.Quote -> {
                    val x = layout.getBoundingBox(offset).left
                    val end = layout.layoutInput.text.text.indexOf('\n', offset)
                    val paragraph = layout.layoutInput.text.paragraphStyles.firstOrNull { it.end > offset }
                    val limit = if (end < 0) layout.layoutInput.text.length else end
                    val boundary = paragraph?.let { if (it.start > offset) it.start else it.end }
                    val stop = minOf(limit, boundary?.minus(1) ?: limit)
                    val quoteBottom = layout.getLineBottom(layout.getLineForOffset(stop)) - scroll
                    drawRect(dividerColor, Offset(x, top), Size(Layout.FrameStroke.toPx(), quoteBottom - top))
                }
                ComposerDivider.Rule -> {
                    val y = (top + bottom - stroke) / 2f
                    drawRect(dividerColor, Offset(0f, y), Size(size.width, stroke))
                }
            }
        }
    }
}
}

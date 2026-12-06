package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import kotlin.math.ceil

internal class ThinkingMarkdownDisclosure(blocks: List<PreparedBlock>) {

    private val prefix = blocks.asSequence().map(PreparedBlock::source)
        .thinkingTextPrefix().take(2).map { it.id to LineBounds() }.toList()

    fun lines(blockId: Int): LineBounds? = prefix.firstOrNull { it.first == blockId }?.second

    fun previewHeight(body: Placeable): Int {
        val first = prefix.firstOrNull()?.second ?: return 0
        val second = prefix.getOrNull(1)?.second
        return sequenceOf(first.second, second?.first, first.first).filterNotNull()
            .map { body[it] }.firstOrNull { it != AlignmentLine.Unspecified }
            ?.coerceIn(0, body.height) ?: 0
    }

    internal class LineBounds {

        val first = HorizontalAlignmentLine(::minOf)
        val second = HorizontalAlignmentLine(::minOf)
        private var textLayout: TextLayoutResult? = null

        val modifier = Modifier.layout { measurable, constraints ->
            val text = measurable.measure(constraints)
            val result = textLayout
            val lines = buildMap<AlignmentLine, Int> {
                if (result != null && result.lineCount > 0) {
                    put(first, ceil(result.getLineBottom(0)).toInt())
                    if (result.lineCount > 1) put(second, ceil(result.getLineBottom(1)).toInt())
                }
            }
            // Alignment lines stay relative to the viewport through nested Markdown list rows.
            layout(text.width, text.height, lines) { text.placeRelative(0, 0) }
        }

        fun update(layout: TextLayoutResult) {
            textLayout = layout
        }
    }
}

internal fun List<ReplyBlock>.hasThinkingTextPrefix(): Boolean = asSequence().thinkingTextPrefix().any()

private fun Sequence<ReplyBlock>.thinkingTextPrefix(): Sequence<ReplyBlock> = flatMap { block ->
    when (block) {
        is ReplyBlock.Paragraph, is ReplyBlock.Heading -> sequenceOf(block)
        is ReplyBlock.Quote -> block.blocks.asSequence().thinkingTextPrefix()
        is ReplyBlock.ListBlock -> block.items.asSequence().flatten().thinkingTextPrefix()
        else -> sequenceOf(block)
    }
}.takeWhile { it is ReplyBlock.Paragraph || it is ReplyBlock.Heading }

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.text.AnnotatedString

internal sealed interface MarkdownBlock {

    data class Text(val text: AnnotatedString, val heading: Boolean = false) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
    data class Picture(val label: String, val source: String, val link: String? = null) : MarkdownBlock
    data class Table(val rows: List<List<List<MarkdownBlock>>>) : MarkdownBlock
}

internal fun List<MarkdownBlock>.hasPictures(): Boolean = any { block ->
    block is MarkdownBlock.Picture || block is MarkdownBlock.Table && block.rows.any { row ->
        row.any { it.hasPictures() }
    }
}

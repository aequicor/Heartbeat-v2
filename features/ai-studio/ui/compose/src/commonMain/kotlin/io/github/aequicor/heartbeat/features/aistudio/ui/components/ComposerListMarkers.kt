package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock

// Shared by the composer and message bubbles. The inset precedes the number,
// independently of the measured column between the marker and the item text.
internal val ReplyBlock.ListBlock.markerInset: Dp get() = if (ordered) AuroraListLayout.NumberInset else Dp.Hairline

internal val TextStyle.listLineHeight get() = fontSize * ListLineRatio
private const val ListLineRatio = 4f / 3f

internal fun ReplyBlock.ListBlock.listLabels(source: String?, level: Int = 0) =
    markerLabels(source?.let { listRows(it) }.orEmpty(), level)

private const val BulletShapes = "•◦▪"

internal fun ReplyBlock.ListBlock.markerLabels(
    rows: List<ComposerListItem?>,
    level: Int,
): List<String> = items.indices.map { index ->
    val raw = rows.getOrNull(index)
    val orderedLabel = raw?.marker ?: "${start.toLong() + index}."
    val check = when (checked.getOrNull(index)) {
        true -> "☑"
        false -> "☐"
        null -> null
    }
    when {
        ordered && check != null -> "$orderedLabel $check"
        ordered -> orderedLabel
        else -> check ?: BulletShapes[level % BulletShapes.length].toString()
    }
}

internal fun TextMeasurer.listColumn(labels: List<String>, style: TextStyle, density: Density): Dp {
    val width = labels.distinct().maxOfOrNull { measure("$it ", style).size.width } ?: 0
    return maxOf(Layout.DocumentListIndent, with(density) { width.toDp() })
}

internal fun ReplyBlock.ListBlock.listDecorations(
    source: String,
    geometry: ComposerMarkdownGeometry?,
    out: MutableList<MarkdownDecoration>,
    level: Int,
) {
    val rows = listRows(source)
    val labels = markerLabels(rows, level)
    val width = geometry?.listColumn(labels) ?: Layout.DocumentListIndent
    rows.forEachIndexed { index, row ->
        if (row == null || row.space.isEmpty()) return@forEachIndexed
        val label = labels[index]
        if (ordered) {
            // Keep digits and separators as individual cursor positions, including
            // ordered tasks where only the checkbox itself is an atomic replacement.
            val length = row.content - row.start
            val gap = if (row.checkbox == null) {
                geometry?.markerGap(source.substring(row.start, row.content - 1), width)
            } else null
            out += MarkdownDecoration(
                construct = row.start until row.start,
                text = "",
                styleRange = row.start until row.content,
                highlights = gap?.let { listOf(AnnotatedString.Range(it, length - 1, length)) }.orEmpty(),
                listMarker = true,
            )
        }
        if (!ordered || row.checkbox != null) {
            val start = if (ordered) row.start + row.marker.length + row.space.length else row.start
            val glyph = label.last().toString()
            val gap = geometry?.markerGap(label, width)
            out += MarkdownDecoration(
                construct = start until row.content,
                text = "$glyph ",
                highlights = gap?.let { listOf(AnnotatedString.Range(it, 1, 2)) }.orEmpty(),
                reveal = IntRange.EMPTY,
                listMarker = true,
            )
        }
    }
}

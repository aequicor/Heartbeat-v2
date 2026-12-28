package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout

internal fun ComposerBlock.layoutDecorations(
    text: String,
    preview: ComposerBlockPreview?,
    density: Density,
): List<MarkdownDecoration> = with(density) {
    val raw = MarkdownDecoration(
        construct = start until start, text = "", styleRange = start until end,
        style = SpanStyle(fontFamily = FontFamily.Monospace),
    )
    when {
        preview == null -> listOf(raw)
        // Give diagnostics a display-only row below the source, outside its caret and selection.
        preview.error != null -> listOf(raw, MarkdownDecoration(end until end, "\n\u200B"))
        else -> listOf(
            MarkdownDecoration(
                construct = start until end,
                // An atomic, zero-width stop. Its selection is painted on the whole card.
                text = "\u200B",
                reveal = IntRange.EMPTY,
                style = SpanStyle(color = Color.Transparent),
                styleRange = start until text.afterLine(end),
                paragraph = ParagraphStyle(
                    lineHeight = (preview.height.coerceAtLeast(Layout.FilePaneHeader.roundToPx()).toDp() +
                        Layout.Space).toSp(),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
            ),
        )
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock

/**
 * Replaces (or styles) a Markdown construct while keeping the source in the field.
 *
 * [construct] is the source range to replace with [text]. When [styleRange] is set, [style] is
 * applied to that source range instead of the replacement. [reveal] is the range that shows the
 * raw Markdown when the caret is inside it.
 */
internal data class MarkdownDecoration(
    val construct: IntRange,
    val text: String,
    val style: SpanStyle? = null,
    val styleRange: IntRange? = null,
    val reveal: IntRange = construct,
    val link: Boolean = false,
    val inlineCode: Boolean = false,
    val url: String? = null,
    val codeSurface: IntRange? = null,
    val highlights: List<AnnotatedString.Range<SpanStyle>> = listOf(),
    val rawOnly: Boolean = false,
    val lineNumber: Int? = null,
    val paragraph: ParagraphStyle? = null,
    val label: String? = null,
    val divider: ComposerDivider? = null,
    val listMarker: Boolean = false,
    val listBreak: Boolean = false,
    val block: ReplyBlock? = null,
)

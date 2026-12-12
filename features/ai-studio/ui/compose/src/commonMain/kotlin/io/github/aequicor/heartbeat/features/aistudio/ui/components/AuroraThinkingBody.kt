package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.lerp
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown

private const val ThinkingLinesPerBlock = 32
private const val ThinkingPreviewMaxLines = 2
private val ThinkingParagraphBreak = Regex("\n[ \t]*\n(?:[ \t]*\n)*")

@Composable
internal fun AuroraThinkingBody(
    eventId: String,
    text: String,
    selection: SelectionState,
) {
    val selecting by remember(selection) { derivedStateOf { selection.selectedTexts.isNotEmpty() } }
    val viewport = remember(eventId) { ThinkingViewport(splitThinkingText(text, listOf(), 0)) }
    // Foundation releases the whole selection when one of its selected text nodes changes.
    val shown = if (selecting && !replyRevealIsFinal()) viewport.displayed else viewport.displayed.update(text)
    SideEffect { viewport.displayed = shown }

    shown.blocks.forEachIndexed { index, block ->
        key(index) {
            val tail = remember { ThinkingTextTail() }
            val modifier = if (index == shown.blocks.lastIndex) tail.modifier else Modifier
            AuroraReplyText(
                block, modifier, HbTypography.Detail.copy(color = AuroraColors.DesktopInk),
                onTextLayout = tail::update, revealSource = shown.source, revealOffset = shown.offsets[index],
            )
        }
    }
}

@Composable
internal fun rememberThinkingPreview(event: WorkEvent, shared: ReplyDocument?): AnnotatedString {
    // Leading separators belong to the full document. In the preview they can consume both lines.
    val source = event.preview.trimStart()
    val monospace = auroraCodeFontFamily()
    return remember(source, monospace, shared) {
        if (event.summary.isBlank()) AnnotatedString(source)
        else thinkingPreviewText(source, monospace, shared ?: parseReplyMarkdown(source))
    }
}

@Composable
internal fun Modifier.thinkingPreviewWidth(preview: AnnotatedString): Modifier {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val style = HbTypography.Caption
    val prefix = remember(preview) {
        val firstBreak = preview.indexOf('\n')
        val nextBreak = if (firstBreak < 0) -1 else preview.indexOf('\n', firstBreak + 1)
        if (nextBreak < 0) preview else preview.subSequence(0, nextBreak)
    }
    val width = measurer.measure(
        prefix, style, softWrap = false, maxLines = ThinkingPreviewMaxLines,
        constraints = Constraints(maxWidth = windowWidth.takeIf { it > 0 } ?: Constraints.Infinity),
    ).size.width
    return widthIn(min = with(LocalDensity.current) { width.toDp() })
}

@Composable
internal fun AuroraThinkingPreview(
    event: WorkEvent, preview: AnnotatedString, color: Color, modifier: Modifier, cascadeReplacement: Boolean,
) {
    if (event.summary.isBlank()) {
        AuroraWorkText(
            preview.text, AuroraWorkRole.Summary, modifier, color, maxLines = ThinkingPreviewMaxLines,
            cascadeReplacement = cascadeReplacement,
        )
        return
    }
    key(event.id) {
        AuroraReplyReveal(streaming = event.status == StepStatus.Current) {
            AuroraReplyText(preview, modifier, HbTypography.Caption.copy(color = color),
                maxLines = ThinkingPreviewMaxLines, overflow = TextOverflow.Ellipsis,
                cascadeReplacement = cascadeReplacement,
            )
        }
    }
}

@Composable
internal fun rememberSharedThinkingCaption(event: WorkEvent): ReplyDocument? {
    if (event.status == StepStatus.Current || event.detailsFormat != DetailFormat.Markdown ||
        event.detailLabel != null || event.command != null || event.files.isNotEmpty()
    ) return null

    val summary = event.summary.trim()
    if (summary.isEmpty()) return null
    val details = event.details.trim()
    val source = when {
        event.hasUnloadedDetails || summary == details -> summary
        // Stored reasoning can carry an abbreviated prefix until its body is opened.
        summary.length > 1 && summary.endsWith('…') && details.startsWith(summary.dropLast(1)) -> details
        else -> return null
    }
    return remember(source) {
        val document = parseReplyMarkdown(source)
        document.takeIf { it.plainText != null || it.blocks.hasThinkingTextPrefix() }
    }
}

@Composable
internal fun AuroraSharedThinkingCaption(
    document: ReplyDocument,
    event: WorkEvent,
    preview: AnnotatedString,
    reference: AuroraReferenceSelection?,
    expansion: () -> Float,
    expanded: Boolean,
    ready: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onPlaced: (Float) -> Unit,
) {
    val progress = expansion()
    val space = AuroraLayout.Space
    val compactStart = AuroraLayout.DesktopWorkIconColumn + space
    val padding = space * progress
    val start = lerp(compactStart, space, progress)
    val textInsets = PaddingValues(start = start, end = padding)
    val panelInsets = if (document.plainText != null) Modifier.padding(textInsets) else Modifier
    val shape = RoundedCornerShape(AuroraLayout.SmallRadius)
    val style = lerp(
        HbTypography.Caption.copy(color = AuroraColors.DesktopWorkMuted),
        HbTypography.Detail.copy(color = AuroraColors.DesktopInk),
        progress,
    )
    val selection = rememberSelectionState()
    val source = reference?.copy(kind = AuroraReferenceSelection.Kind.Reasoning)
    val rawText = if (event.hasUnloadedDetails) event.summary else event.details
    val click = if (expanded) Modifier else Modifier.clickable(
        interactionSource = null, indication = null, enabled = ready, onClick = onClick,
    )
    AuroraReferenceRegion(
        source, rawText, selection,
        modifier.then(WorkMarkdownIntrinsicSize).fillMaxWidth().layout { measurable, constraints ->
            val panel = measurable.measure(constraints)
            layout(panel.width, panel.height) {
                panel.placeRelative(0, 0)
                onPlaced(progress)
            }
        }.then(click).padding(end = space)
            .background(AuroraColors.WorkAccess.copy(alpha = progress), shape)
            .border(AuroraLayout.Stroke, AuroraColors.WorkDivider.copy(alpha = progress), shape)
            .padding(vertical = padding).then(panelInsets),
    ) {
        ProvideRichSelectionClipboard(selection) {
            SelectionContainer(state = selection) {
                val plain = document.plainText
                if (plain != null) {
                    val paragraphs = remember(plain) { plain.split(ThinkingParagraphBreak).map(::AnnotatedString) }
                    ThinkingCaptionViewport(paragraphs, style, progress, cascadeReplacement = !expanded)
                } else {
                    CompositionLocalProvider(LocalAuroraRichInk provides WorkDetailRichInk) {
                        ThinkingMarkdownViewport(
                            document, preview, selection, style, progress, textInsets, cascadeReplacement = !expanded,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingMarkdownViewport(
    document: ReplyDocument,
    preview: AnnotatedString,
    selection: SelectionState,
    style: TextStyle,
    progress: Float,
    textInsets: PaddingValues,
    cascadeReplacement: Boolean,
) {
    // Keep the prepared preview visible while a loaded continuation is being styled.
    val prepared = rememberPreparedDocument(document, auroraCodeFontFamily())
    val blocks = selectedPreparedDocument(prepared, selection, preserveWhenFinal = true)?.blocks
    if (blocks == null) {
        Box(Modifier.padding(textInsets)) {
            ThinkingCaptionViewport(listOf(preview), style, progress = 0f, cascadeReplacement = cascadeReplacement)
        }
        return
    }
    val disclosure = remember(blocks) { ThinkingMarkdownDisclosure(blocks) }
    val viewport = Modifier.clipToBounds().layout { measurable, constraints ->
        val body = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val preview = disclosure.previewHeight(body)
        val height = (preview + (body.height - preview) * progress).roundToInt()
        layout(body.width, constraints.constrainHeight(height)) { body.placeRelative(0, 0) }
    }
    AuroraRichBlocks(
        blocks, touch = false, streaming = false, modifier = viewport, bodyStyle = style,
        thinkingDisclosure = disclosure, thinkingExpansion = progress,
        textInsets = textInsets,
    )
}

@Composable
private fun ThinkingCaptionViewport(
    paragraphs: List<AnnotatedString>, style: TextStyle, progress: Float, cascadeReplacement: Boolean,
) {
    val textLayouts = remember(paragraphs) { arrayOfNulls<TextLayoutResult>(paragraphs.size) }
    val paragraphGap = AuroraLayout.ContentInset * progress
    Layout(
        modifier = Modifier.clipToBounds(),
        content = {
            paragraphs.forEachIndexed { index, paragraph ->
                AuroraReplyText(
                    paragraph, style = style, onTextLayout = { textLayouts[index] = it }, animateReveal = false,
                    cascadeReplacement = cascadeReplacement && progress == 0f,
                )
            }
        },
    ) { measurables, constraints ->
        val gap = paragraphGap.roundToPx()
        val paragraphConstraints = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val measured = measurables.map { it.measure(paragraphConstraints) }
        var remainingLines = ThinkingPreviewMaxLines
        var previewHeight = 0
        var fullHeight = 0
        measured.forEachIndexed { index, paragraph ->
            if (index > 0) fullHeight += gap
            val textLayout = textLayouts[index]
            if (remainingLines > 0 && textLayout != null && textLayout.lineCount > 0) {
                val included = minOf(remainingLines, textLayout.lineCount)
                previewHeight = fullHeight + ceil(textLayout.getLineBottom(included - 1)).toInt()
                remainingLines -= included
            }
            fullHeight += paragraph.height
        }
        val height = (previewHeight + (fullHeight - previewHeight) * progress).roundToInt()
        val width = measured.maxOfOrNull { it.width } ?: 0
        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
            // The prefix stays in place while the continuation is clipped from the bottom.
            var y = 0
            measured.forEach { paragraph ->
                paragraph.placeRelative(0, y)
                y += paragraph.height + gap
            }
        }
    }
}

private fun thinkingPreviewText(source: String, monospace: FontFamily, document: ReplyDocument): AnnotatedString {
    document.plainText?.let { return AnnotatedString(it) }
    val lines = document.blocks.flatMap(ReplyBlock::thinkingPreviewLines)
    return thinkingPreviewText(lines, monospace).takeUnless { it.isEmpty() } ?: AnnotatedString(source)
}

private fun thinkingPreviewText(lines: List<List<ReplyInline>>, monospace: FontFamily): AnnotatedString =
    buildAnnotatedString {
        lines.forEachIndexed { index, line ->
            if (index > 0) append('\n')
            for (span in line) {
                val start = length
                withStyle(span.replyInlineSpanStyle(monospace)) { append(span.text) }
                if (span.code && length > start) addStringAnnotation(InlineCodeAnnotation, "", start, length)
            }
        }
    }

// A subtitle keeps inline formatting in a single two-line text node.
private fun ReplyBlock.thinkingPreviewLines(): List<List<ReplyInline>> = when (this) {
    is ReplyBlock.Paragraph -> lines
    is ReplyBlock.Heading -> listOf(text.map { it.copy(bold = true) })
    is ReplyBlock.Quote -> blocks.flatMap(ReplyBlock::thinkingPreviewLines)
    is ReplyBlock.ListBlock -> items.flatten().flatMap(ReplyBlock::thinkingPreviewLines)
    is ReplyBlock.Table -> listOf(header.flatten())
    is ReplyBlock.Code -> source.lines().map { listOf(ReplyInline(it, code = true)) }
    is ReplyBlock.Diagram -> source.lines().map { listOf(ReplyInline(it, code = true)) }
    is ReplyBlock.Rule -> emptyList()
}

private class ThinkingViewport(var displayed: ThinkingText)

private class ThinkingText(
    val source: String,
    val blocks: List<String>,
    private val tailStart: Int,
) {
    val offsets = blocks.runningFold(0) { offset, block -> offset + block.length + 1 }

    fun update(text: String): ThinkingText = when {
        text == source -> this
        text.startsWith(source) -> splitThinkingText(text, blocks.subList(0, blocks.lastIndex), tailStart)
        else -> splitThinkingText(text, listOf(), 0)
    }
}

private fun splitThinkingText(source: String, prefix: List<String>, tailStart: Int): ThinkingText {
    val blocks = prefix.toMutableList()
    val lastContent = source.indexOfLast { !it.isWhitespace() }
    var start = tailStart
    var cursor = tailStart
    var lines = 0
    while (cursor < source.length) {
        val newline = source.indexOf('\n', cursor)
        // Keep trailing blank lines in the last selectable node until more content arrives.
        if (newline < 0 || newline >= lastContent) break
        lines++
        if (lines >= ThinkingLinesPerBlock && source.getOrNull(newline - 1) != '\r') {
            // SelectionContainer inserts this same newline when copying across the two nodes.
            blocks.add(source.substring(start, newline))
            start = newline + 1
            lines = 0
        }
        cursor = newline + 1
    }
    blocks.add(if (start == 0) source else source.substring(start))
    return ThinkingText(source, blocks, start)
}

/** Keeps trailing paragraph separators copyable without reserving blank rows below thinking. */
internal class ThinkingTextTail : LayoutModifier {
    private var height: Int? = null
    val modifier: Modifier = Modifier.clipToBounds().then(this)

    fun update(result: TextLayoutResult) {
        val last = result.layoutInput.text.indexOfLast { !it.isWhitespace() }
        height = if (last < 0) 0 else ceil(result.getLineBottom(result.getLineForOffset(last))).toInt()
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.maxIntrinsicWidth(height)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints) =
        measurable.measure(constraints).let { text ->
            val shown = constraints.constrainHeight(minOf(text.height, height ?: text.height))
            layout(text.width, shown) { text.placeRelative(0, 0) }
        }
}

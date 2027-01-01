@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

@Composable
internal fun AuroraRichDocument(
    document: ReplyDocument,
    touch: Boolean,
    selection: SelectionState,
    modifier: Modifier = Modifier,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    fallbackText: String = "",
    streaming: Boolean = false,
    preparingHeight: Dp = Dp.Hairline,
    prepared: PreparedDocument? = null,
    archiveReveal: ArchiveReveal? = null,
    htmlEmbeds: Map<Int, @Composable () -> Unit> = mapOf(),
) {
    val plain = document.plainText
    if (plain != null) {
        val body = archiveReveal?.let { reveal -> Modifier.onPlaced { reveal.markPlaced() } } ?: Modifier
        ProvideRichSelectionClipboard(selection) {
            SelectionContainer(state = selection, modifier = modifier) {
                val rendered = remember(plain) { AnnotatedString(plain.withoutTrailingBlankLines()) }
                AuroraTimestampParagraph(rendered, body, auroraMessageStyle(), onTextLayout)
            }
        }
        return
    }

    val monospace = auroraCodeFontFamily()
    val ink = currentAuroraRichInk()
    val ready = prepared?.takeIf { it.monospace == monospace && it.ink == ink }
        ?: rememberPreparedDocument(document, monospace)
    val visible = selectedPreparedDocument(ready, selection)
    ProvideRichSelectionClipboard(selection) {
        SelectionContainer(state = selection, modifier = modifier) {
            val blocks = visible?.blocks
            when {
                blocks != null -> AuroraDocumentBlocks(
                    blocks, touch, streaming, preparingHeight, archiveReveal,
                    measureTimestampTail = !streaming, htmlEmbeds = htmlEmbeds,
                )
                fallbackText.isNotEmpty() -> AuroraReplyText(fallbackText, style = auroraMessageStyle())
                preparingHeight > Dp.Hairline -> AuroraPreparingReply(minHeight = preparingHeight)
            }
        }
    }
}

@Composable
internal fun selectedPreparedDocument(
    latest: PreparedDocument?,
    selection: SelectionState,
    preserveWhenFinal: Boolean = false,
): PreparedDocument? {
    if (!preserveWhenFinal && replyRevealIsFinal()) return latest
    val display = remember(selection) { DocumentSelectionRevision() }
    val selected = selection.selectedTexts
    val pinned = if (selected === display.selected) display.pinned else display.visible?.throughSelection(selected)
    val visible = if (selected.isEmpty()) latest else pinned?.appendNewBlocks(latest) ?: latest
    SideEffect {
        display.selected = selected
        display.pinned = if (selected.isEmpty()) null else pinned
        display.visible = visible
    }
    return visible
}

private class DocumentSelectionRevision {
    var selected: List<AnnotatedString> = listOf()
    var pinned: PreparedDocument? = null
    var visible: PreparedDocument? = null
}

@Composable
internal fun AuroraRichBlocks(
    blocks: List<PreparedBlock>,
    touch: Boolean,
    streaming: Boolean,
    modifier: Modifier = Modifier,
    firstGroup: Boolean = true,
    followsHeading: Boolean = false,
    bodyStyle: TextStyle = auroraMessageStyle(),
    measureTimestampTail: Boolean = false,
    htmlEmbeds: Map<Int, @Composable () -> Unit> = mapOf(),
    thinkingDisclosure: ThinkingMarkdownDisclosure? = null,
    thinkingExpansion: Float = 1f,
    textInsets: PaddingValues? = null,
) {
    Column(modifier) {
        blocks.forEachIndexed { index, prepared ->
            val block = prepared.source
            key(block.id, block::class) {
                val gap = when {
                    index == 0 && firstGroup -> Dp.Hairline
                    block is ReplyBlock.Heading -> AuroraLayout.DocumentHeadingGap
                    block is ReplyBlock.ListBlock -> AuroraListLayout.BlockGap
                    block is ReplyBlock.Paragraph && blocks.getOrNull(index - 1)?.source is ReplyBlock.ListBlock ->
                        AuroraListLayout.BlockGap
                    (if (index == 0) followsHeading else blocks[index - 1].source is ReplyBlock.Heading) ->
                        AuroraLayout.Space
                    else -> AuroraLayout.ContentInset
                } * thinkingExpansion
                // Text applies its own gap so long documents do not create a layout node per separator.
                val textBlock = block is ReplyBlock.Heading || block is ReplyBlock.Paragraph
                if (!textBlock && gap > Dp.Hairline) Spacer(Modifier.height(gap))
                val embeddedHtml = htmlEmbeds[block.id]
                val fullWidth = textInsets != null && prepared.hasOwnViewport
                CompositionLocalProvider(LocalReplyRevealBlock provides block.id) {
                    if (embeddedHtml != null && block is ReplyBlock.Paragraph &&
                        block.lines.flatten().singleOrNull { it.text.isNotBlank() }?.linkTarget != null
                    ) {
                        if (gap > Dp.Hairline) Spacer(Modifier.height(gap))
                        embeddedHtml()
                    } else {
                        val render: @Composable () -> Unit = {
                            AuroraRichBlock(
                                prepared, touch, if (textBlock) gap else Dp.Hairline, streaming, bodyStyle,
                                measureTimestampTail && index == blocks.lastIndex && embeddedHtml == null,
                                thinkingDisclosure, thinkingExpansion, fullWidth,
                            )
                        }
                        if (textInsets != null && !fullWidth) Box(Modifier.padding(textInsets)) { render() }
                        else render()
                        if (embeddedHtml != null) {
                            Spacer(Modifier.height(AuroraLayout.ContentInset))
                            embeddedHtml()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraRichBlock(
    prepared: PreparedBlock,
    touch: Boolean,
    textGap: Dp,
    streaming: Boolean,
    bodyStyle: TextStyle,
    measureTimestampTail: Boolean,
    thinkingDisclosure: ThinkingMarkdownDisclosure?,
    thinkingExpansion: Float,
    fullWidth: Boolean,
) {
    val workspaceInk = AuroraColors.current
    val textPadding = if (textGap > Dp.Hairline) Modifier.padding(top = textGap) else Modifier
    val lines = thinkingDisclosure?.lines(prepared.source.id)
    val textBounds = textPadding.then(lines?.modifier ?: Modifier)
    when (val block = prepared.source) {
        is ReplyBlock.Paragraph -> if (measureTimestampTail) {
            AuroraTimestampParagraph(prepared.text, textPadding, bodyStyle)
        } else {
            AuroraReplyText(
                prepared.text, textBounds, style = bodyStyle, onTextLayout = { lines?.update(it) },
                animateReveal = thinkingDisclosure == null,
            )
        }
        is ReplyBlock.Heading -> AuroraRichHeading(
            prepared.text, block.level, touch, bodyStyle, textBounds, measureTimestampTail, lines, thinkingExpansion,
        )
        is ReplyBlock.Quote -> Box(
            Modifier.drawBehind {
                val stroke = AuroraLayout.FrameStroke.toPx()
                val x = if (layoutDirection == LayoutDirection.Ltr) stroke / 2 else size.width - stroke / 2
                drawLine(workspaceInk.MessageDivider, Offset(x, 0f), Offset(x, size.height), stroke)
            }.padding(start = AuroraLayout.ContentInset),
        ) {
            AuroraRichBlocks(
                prepared.children.single(), touch, streaming, bodyStyle = bodyStyle,
                measureTimestampTail = measureTimestampTail,
                thinkingDisclosure = thinkingDisclosure, thinkingExpansion = thinkingExpansion,
            )
        }
        is ReplyBlock.ListBlock -> AuroraRichList(
            block, prepared, touch, streaming, bodyStyle, measureTimestampTail,
            thinkingDisclosure, thinkingExpansion,
        )
        is ReplyBlock.Table -> AuroraReplyArrivalBlock {
            AuroraRichTable(requireNotNull(prepared.table), touch, fullWidth)
        }
        is ReplyBlock.Rule -> AuroraReplyArrivalBlock {
            Spacer(Modifier.fillMaxWidth().height(AuroraLayout.Stroke).background(workspaceInk.MessageDivider))
        }
        is ReplyBlock.Code, is ReplyBlock.Diagram -> AuroraReplyArrivalBlock {
            AuroraSourceBlock(
                block, touch, streaming, prepared.code, codeHeading = prepared.codeHeading, fullWidth = fullWidth,
            )
        }
    }
}

internal fun Modifier.auroraEmbeddedBlockBorder(color: Color, shape: Shape, fullWidth: Boolean): Modifier =
    if (fullWidth) drawWithContent {
        drawContent()
        val stroke = AuroraLayout.Stroke.roundToPx().coerceAtLeast(1).toFloat()
        drawRect(color, size = Size(size.width, stroke))
        drawRect(color, Offset(0f, size.height - stroke), Size(size.width, stroke))
    } else border(AuroraLayout.Stroke, color, shape)

@Composable
private fun AuroraRichHeading(
    text: AnnotatedString, level: Int, touch: Boolean, body: TextStyle, modifier: Modifier,
    measureTimestampTail: Boolean, lines: ThinkingMarkdownDisclosure.LineBounds?, thinkingExpansion: Float,
) {
    val (size, line) = auroraHeadingSize(level, body.fontSize.value, touch)
    val compact = body.copy(fontWeight = FontWeight.SemiBold)
    val style = lerp(compact, compact.copy(fontSize = size.sp, lineHeight = line.sp), thinkingExpansion)
    val heading = modifier.semantics { heading() }
    if (measureTimestampTail) AuroraTimestampParagraph(text, heading, style)
    else AuroraReplyText(
        text, heading, style, onTextLayout = { lines?.update(it) }, animateReveal = lines == null,
    )
}

@Composable
private fun AuroraRichList(
    block: ReplyBlock.ListBlock,
    prepared: PreparedBlock,
    touch: Boolean,
    streaming: Boolean,
    bodyStyle: TextStyle,
    measureTimestampTail: Boolean,
    thinkingDisclosure: ThinkingMarkdownDisclosure?,
    thinkingExpansion: Float,
) {
    val items = prepared.children
    val labels = prepared.listLabels
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val markerWidth = remember(labels, bodyStyle, density, measurer) { measurer.listColumn(labels, bodyStyle, density) }
    val itemStyle = bodyStyle.copy(lineHeight = bodyStyle.listLineHeight)
    Column(
        modifier = Modifier.padding(start = block.markerInset),
        verticalArrangement = Arrangement.spacedBy(AuroraListLayout.ItemGap * thinkingExpansion),
    ) {
        items.forEachIndexed { index, item ->
            val checked = block.checked.getOrNull(index)
            val marker = labels[index]
            Row {
                val status = if (checked == null) Modifier else Modifier.semantics {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(checked)
                }
                val label = remember(prepared, index) { listMarkerText(marker, prepared.listRows.getOrNull(index)) }
                AuroraReplyText(label, Modifier.widthIn(min = markerWidth).then(status), itemStyle,
                    revealKey = "marker/$index")
                Column(Modifier.weight(1f, fill = false)) {
                    AuroraRichBlocks(
                        item, touch, streaming, bodyStyle = itemStyle,
                        measureTimestampTail = measureTimestampTail && index == items.lastIndex,
                        thinkingDisclosure = thinkingDisclosure, thinkingExpansion = thinkingExpansion,
                    )
                }
            }
        }
    }
}

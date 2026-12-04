package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.Document
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.diagramKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.markdown_expand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

@Composable
@Suppress("InjectDispatcher") // The visible revision owns Markdown preparation and bitmap decoding.
internal fun MarkdownViewerPreview(
    document: Document,
    levelId: String,
    scroll: ScrollState,
    columnWidth: Dp,
    touch: Boolean,
    restoreOpener: String?,
    onRestored: () -> Unit,
    onAction: (Action) -> Unit,
) {
    val parsed by produceState<ReplyDocument?>(null, document.text) {
        value = withContext(Dispatchers.Default) { parseReplyMarkdown(document.text) }
    }
    val currentAction by rememberUpdatedState(onAction)
    val targets = remember(parsed) { parsed?.linkedTargets().orEmpty() }
    for (target in targets) {
        key(target) {
            LaunchedEffect(levelId, target, document.text) {
                if (target !in document.links) currentAction(Action.ResolvePreview(levelId, target))
            }
        }
    }
    val approved = document.links.filterValues { it != null }
    val visible = remember(parsed, approved) {
        parsed?.let { it.copy(blocks = it.blocks.map { block -> block.plainDeniedLinks(approved.keys) }) }
    }
    val prepared = visible?.let { rememberPreparedDocument(it, auroraCodeFontFamily()) }
    val uriHandler = LocalUriHandler.current
    val scopedUriHandler = remember(levelId, approved, uriHandler) {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (uri in approved) currentAction(Action.OpenLink(levelId, uri, "link:$uri"))
                else if (uri.startsWith("https://", true) || uri.startsWith("http://", true) || uri.startsWith("mailto:", true)) {
                    uriHandler.openUri(uri)
                }
            }
        }
    }
    val bodyStyle = HbTypography.Label.copy(fontSize = 16.sp, lineHeight = 22.sp, color = Colors.DesktopInk)
    Box(Modifier.fillMaxSize().background(Colors.ViewerSurface)) {
        Box(Modifier.fillMaxWidth().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            CompositionLocalProvider(LocalUriHandler provides scopedUriHandler) {
                SelectionContainer {
                    Column(Modifier.width(columnWidth).padding(start = 24.dp, end = 24.dp, top = 38.dp, bottom = 24.dp)) {
                        if (prepared == null && document.text.isNotEmpty()) {
                            BasicText(document.text, style = bodyStyle)
                        }
                        prepared?.blocks?.forEachIndexed { i, block ->
                            key(block.source.id, block.source::class) {
                                val paragraph = block.source as? ReplyBlock.Paragraph
                                val target = paragraph?.lines?.singleOrNull()?.singleOrNull()?.linkTarget
                                val embedded = target?.let(approved::get)?.takeIf { it.previewAvailable }?.file
                                val hasLinkedBadge = paragraph?.lines?.any { line ->
                                    line.any { it.linkTarget?.let(approved::containsKey) == true }
                                } == true
                                val previous = prepared.blocks.getOrNull(i - 1)?.source as? ReplyBlock.Heading
                                val heading = block.source as? ReplyBlock.Heading
                                when {
                                    heading != null && heading.level <= 3 -> {
                                        val (size, line) = when (heading.level) {
                                            1 -> 34.sp to 41.sp
                                            2 -> 22.sp to 26.sp
                                            else -> 19.sp to 24.sp
                                        }
                                        AuroraReplyText(
                                            block.text, Modifier.padding(top = if (i == 0) 0.dp else 14.dp),
                                            style = bodyStyle.copy(fontSize = size, lineHeight = line, fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                    paragraph != null && previous?.level == 1 && target == null && !hasLinkedBadge -> AuroraReplyText(
                                        block.text, Modifier.padding(top = 10.dp),
                                        style = bodyStyle.copy(color = Colors.DesktopWorkMuted, fontSize = 17.sp, lineHeight = 20.sp),
                                    )
                                    target != null && embedded != null -> MarkdownEmbeddedFile(
                                        embedded, touch, "embed:${block.source.id}", restoreOpener, onRestored,
                                        onOpen = { currentAction(Action.OpenLink(levelId, target, it)) },
                                        modifier = Modifier.padding(top = if (i == 0) 0.dp else 12.dp),
                                    )
                                    hasLinkedBadge ->
                                        MarkdownLinkParagraph(
                                            block.text, approved.keys, bodyStyle, block.source.id, restoreOpener, onRestored,
                                            onOpen = { uri, opener -> currentAction(Action.OpenLink(levelId, uri, opener)) },
                                            modifier = Modifier.padding(top = if (i == 0) 0.dp else 10.dp),
                                        )
                                    else -> AuroraRichBlocks(listOf(block), touch, streaming = false,
                                        firstGroup = i == 0, followsHeading = previous != null, bodyStyle = bodyStyle)
                                }
                            }
                        }
                    }
                }
            }
        }
        MarkdownViewerScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun MarkdownLinkParagraph(
    text: AnnotatedString,
    approved: Set<String>,
    style: TextStyle,
    paragraphId: Int,
    restoreOpener: String?,
    onRestored: () -> Unit,
    onOpen: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val links = remember(text, approved) {
        text.getLinkAnnotations(0, text.length).mapNotNull { range ->
            val url = (range.item as? LinkAnnotation.Url)?.url?.takeIf { it in approved } ?: return@mapNotNull null
            Triple(range.start, range.end, url)
        }.sortedBy { it.first }
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val badgeStyle = HbTypography.Metadata.copy(
        color = Color(0xFF3B245C), fontSize = 14.sp, fontWeight = FontWeight.Medium,
    )
    val content = links.mapIndexed { index, (start, end, url) ->
        val opener = "inline:$paragraphId:$index"
        val label = text.text.substring(start, end).trim()
        val width = with(density) { (measurer.measure(label, style = badgeStyle).size.width + 28.dp.toPx()).toSp() }
        opener to InlineTextContent(Placeholder(width, 25.sp, PlaceholderVerticalAlign.TextCenter)) {
            val focus = rememberMarkdownOpener(opener, restoreOpener, onRestored)
            Box(
                Modifier.fillMaxSize().focusRequester(focus)
                    .background(Color(0xFFECE7F2), RoundedCornerShape(4.dp))
                    .semantics { contentDescription = label }
                    .clickable { onOpen(url, opener) },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(label, style = badgeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }.toMap()
    val decorated = remember(text, links) {
        buildAnnotatedString {
            var offset = 0
            links.forEachIndexed { index, (start, end, _) ->
                append(text.subSequence(offset, start))
                appendInlineContent("inline:$paragraphId:$index", text.text.substring(start, end).trim())
                offset = end
            }
            append(text.subSequence(offset, text.length))
        }
    }
    BasicText(decorated, modifier, style, inlineContent = content)
}

@Composable
@Suppress("InjectDispatcher") // Decode a single authorized attachment while its card is visible.
private fun MarkdownEmbeddedFile(
    file: File,
    touch: Boolean,
    opener: String,
    restoreOpener: String?,
    onRestored: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier,
) {
    val format = file.diagramKind
    val focus = rememberMarkdownOpener(opener, restoreOpener, onRestored)
    val reveal = rememberAttachmentRevealAction(file)
    if (format != null) {
        Column(modifier) {
            AuroraSourceBlock(
                ReplyBlock.Diagram(0, format, file.previewText().orEmpty(), closed = true),
                touch = touch,
                streaming = false,
                expandButtonModifier = Modifier.focusRequester(focus),
                toolbarActions = { AttachmentRevealButton(reveal) },
                onExpand = { onOpen(opener) },
            )
            reveal?.error?.let {
                AuroraText(it, Modifier.padding(horizontal = 12.dp), small = true, color = Colors.Error)
            }
        }
        return
    }
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = try {
            file.image?.let { image ->
                withContext(Dispatchers.Default) { file.imageBytes()?.let { decodeAttachmentPreview(it, image) } }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    val shape = RoundedCornerShape(5.dp)
    val bodyOpener = "$opener:body"
    val bodyFocus = rememberMarkdownOpener(bodyOpener, restoreOpener, onRestored)
    Column(modifier.fillMaxWidth().border(1.dp, Colors.HeaderOutline, shape)) {
        Row(
            Modifier.fillMaxWidth().height(38.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(file.name, Modifier.weight(1f), style = HbTypography.Label.copy(color = Colors.DesktopInk),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(file.kind, style = HbTypography.Metadata.copy(color = Colors.DesktopWorkMuted))
            AttachmentRevealButton(reveal)
            MarkdownIconButton("Развернуть превью", Modifier.focusRequester(focus), onClick = { onOpen(opener) }) {
                MarkdownViewerIcon(Res.drawable.markdown_expand, 16.dp)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Colors.HeaderOutline))
        Box(
            Modifier.fillMaxWidth().focusRequester(bodyFocus).clickable { onOpen(bodyOpener) }.padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val rendered = bitmap
            if (rendered != null) {
                Image(
                    rendered, file.name,
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 340.dp, max = 340.dp)
                        .border(1.dp, Colors.HeaderOutline, shape).padding(8.dp),
                )
            } else {
                BasicText(file.previewText()?.lineSequence()?.take(8)?.joinToString("\n")?.take(1200) ?: file.name,
                    style = HbTypography.Code.copy(color = Colors.DesktopWorkMuted), maxLines = 8, overflow = TextOverflow.Ellipsis)
            }
        }
        reveal?.error?.let {
            AuroraText(it, Modifier.padding(horizontal = 12.dp), small = true, color = Colors.Error)
        }
    }
}

@Composable
private fun rememberMarkdownOpener(id: String, restoreOpener: String?, onRestored: () -> Unit): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(id, restoreOpener) {
        if (id == restoreOpener) {
            focus.requestFocus()
            onRestored()
        }
    }
    return focus
}

private fun ReplyDocument.linkedTargets(): Set<String> = buildSet {
    fun visit(block: ReplyBlock) {
        fun addLinks(spans: List<ReplyInline>) { spans.mapNotNullTo(this, ReplyInline::linkTarget) }
        when (block) {
            is ReplyBlock.Paragraph -> block.lines.forEach(::addLinks)
            is ReplyBlock.Heading -> addLinks(block.text)
            is ReplyBlock.ListBlock -> block.items.forEach { it.forEach(::visit) }
            is ReplyBlock.Quote -> block.blocks.forEach(::visit)
            is ReplyBlock.Table -> {
                block.header.forEach(::addLinks)
                block.rows.forEach { it.forEach(::addLinks) }
            }
            else -> Unit
        }
    }
    blocks.forEach(::visit)
}

private fun ReplyBlock.plainDeniedLinks(approved: Set<String>): ReplyBlock {
    fun sanitize(spans: List<ReplyInline>): List<ReplyInline> = spans.map {
        if (it.linkTarget != null && it.linkTarget !in approved) it.copy(attachmentReference = false, linkTarget = null)
        else it
    }
    return when (this) {
        is ReplyBlock.Paragraph -> copy(lines = lines.map(::sanitize))
        is ReplyBlock.Heading -> copy(text = sanitize(text))
        is ReplyBlock.ListBlock -> copy(items = items.map { item -> item.map { it.plainDeniedLinks(approved) } })
        is ReplyBlock.Quote -> copy(blocks = blocks.map { it.plainDeniedLinks(approved) })
        is ReplyBlock.Table -> copy(header = header.map(::sanitize), rows = rows.map { it.map(::sanitize) })
        else -> this
    }
}

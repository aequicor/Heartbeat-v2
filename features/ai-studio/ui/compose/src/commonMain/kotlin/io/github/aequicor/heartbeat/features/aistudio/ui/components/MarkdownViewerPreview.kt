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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.MarkdownLayout as Doc
import ru.aequicor.uikit.workspace.ViewerLayout as Viewer
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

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
    val workspaceInk = Colors.current
    val parsed by rememberLoadedState(document.text) {
        withContext(Dispatchers.Default) { parseReplyMarkdown(document.text) }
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
    val bodyStyle = HbTypography.Label.copy(fontSize = Doc.BodySize,
        lineHeight = Doc.BodyLine, color = workspaceInk.DesktopInk)
    Box(Modifier.fillMaxSize().background(workspaceInk.ViewerSurface)) {
        Box(Modifier.fillMaxWidth().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            CompositionLocalProvider(LocalUriHandler provides scopedUriHandler) {
                SelectionContainer {
                    Column(Modifier.width(columnWidth).padding(start = Doc.PageInset,
                        end = Doc.PageInset, top = Doc.PageTop, bottom = Doc.PageInset)) {
                        if (prepared == null && document.text.isNotEmpty()) {
                            KitText(document.text, style = bodyStyle)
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
                                            1 -> Doc.TitleSize to Doc.TitleLine
                                            2 -> Doc.HeadingSize to Doc.HeadingLine
                                            else -> Doc.SubheadingSize to Doc.SubheadingLine
                                        }
                                        AuroraReplyText(
                                            block.text,
                                                Modifier.padding(top = if (i == 0) Dp.Hairline else Doc.HeadingGap),
                                            style = bodyStyle.copy(fontSize = size, lineHeight = line, fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                    paragraph != null && previous?.level == 1 && target == null && !hasLinkedBadge -> AuroraReplyText(
                                        block.text, Modifier.padding(top = Layout.ChromeInset),
                                        style = bodyStyle.copy(color = workspaceInk.DesktopWorkMuted,
                                            fontSize = Doc.SubtitleSize, lineHeight = Doc.SubtitleLine),
                                    )
                                    target != null && embedded != null -> MarkdownEmbeddedFile(
                                        embedded, touch, "embed:${block.source.id}", restoreOpener, onRestored,
                                        onOpen = { currentAction(Action.OpenLink(levelId, target, it)) },
                                        modifier = Modifier
                                            .padding(top = if (i == 0) Dp.Hairline else Layout.ContentInset),
                                    )
                                    hasLinkedBadge ->
                                        MarkdownLinkParagraph(
                                            block.text, approved.keys, bodyStyle, block.source.id, restoreOpener, onRestored,
                                            onOpen = { uri, opener -> currentAction(Action.OpenLink(levelId, uri, opener)) },
                                            modifier = Modifier
                                                .padding(top = if (i == 0) Dp.Hairline else Layout.ChromeInset),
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
    val workspaceShapes = WorkspaceShapes.current
    val screenMarkdownRoles = Doc.current
    val links = remember(text, approved) {
        text.getLinkAnnotations(0, text.length).mapNotNull { range ->
            val url = (range.item as? LinkAnnotation.Url)?.url?.takeIf { it in approved } ?: return@mapNotNull null
            Triple(range.start, range.end, url)
        }.sortedBy { it.first }
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val badgeStyle = HbTypography.Metadata.copy(
        color = screenMarkdownRoles.LinkInk, fontSize = Doc.LinkSize, fontWeight = FontWeight.Medium,
    )
    val content = links.mapIndexed { index, (start, end, url) ->
        val opener = "inline:$paragraphId:$index"
        val label = text.text.substring(start, end).trim()
        val width = with(density) { (measurer.measure(label, style = badgeStyle).size.width + Doc.LinkPadding.toPx())
            .toSp() }
        opener to InlineTextContent(Placeholder(width, Doc.LinkHeight, PlaceholderVerticalAlign.TextCenter)) {
            val focus = rememberMarkdownOpener(opener, restoreOpener, onRestored)
            Box(
                Modifier.fillMaxSize().focusRequester(focus)
                    .background(screenMarkdownRoles.LinkFill, workspaceShapes.rounded(Doc.LinkRadius))
                    .semantics { contentDescription = label }
                    .clickable { onOpen(url, opener) },
                contentAlignment = Alignment.Center,
            ) {
                KitText(label, style = badgeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    KitText(decorated, modifier, style, inlineContent = content)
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
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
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
                AuroraText(it, Modifier.padding(horizontal = Layout.ContentInset), small = true,
                    color = workspaceInk.Error)
            }
        }
        return
    }
    val bitmap by rememberLoadedState(file) {
        withContext(Dispatchers.Default) {
            try {
                file.image?.let { image -> file.imageBytes()?.let { decodeAttachmentPreview(it, image) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    val shape = workspaceShapes.rounded(Viewer.FieldRadius)
    val bodyOpener = "$opener:body"
    val bodyFocus = rememberMarkdownOpener(bodyOpener, restoreOpener, onRestored)
    Column(modifier.fillMaxWidth().border(Layout.Stroke, workspaceInk.HeaderOutline, shape)) {
        Row(
            Modifier.fillMaxWidth().height(Doc.PreviewHeader).padding(start = Doc.PreviewInset, end = Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitText(file.name, Modifier.weight(1f), style = HbTypography.Label.copy(color = workspaceInk.DesktopInk),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            KitText(file.kind, style = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted))
            AttachmentRevealButton(reveal)
            MarkdownIconButton("Развернуть превью", Modifier.focusRequester(focus), onClick = { onOpen(opener) }) {
                MarkdownViewerIcon(Res.drawable.markdown_expand, Layout.Glyph)
            }
        }
        Box(Modifier.fillMaxWidth().height(Layout.Stroke).background(workspaceInk.HeaderOutline))
        Box(
            Modifier.fillMaxWidth().focusRequester(bodyFocus).clickable { onOpen(bodyOpener) }
                .padding(Layout.ContentInset),
            contentAlignment = Alignment.Center,
        ) {
            val rendered = bitmap
            if (rendered != null) {
                Image(
                    rendered, file.name,
                    Modifier.widthIn(max = Doc.PreviewWidth).fillMaxWidth()
                        .heightIn(min = Doc.PreviewHeight, max = Doc.PreviewHeight)
                        .border(Layout.Stroke, workspaceInk.HeaderOutline, shape).padding(Layout.Space),
                )
            } else {
                KitText(file.previewText()?.lineSequence()?.take(8)?.joinToString("\n")?.take(1200) ?: file.name,
                    style = HbTypography.Code.copy(color = workspaceInk.DesktopWorkMuted), maxLines = 8,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        reveal?.error?.let {
            AuroraText(it, Modifier.padding(horizontal = Layout.ContentInset), small = true, color = workspaceInk.Error)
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

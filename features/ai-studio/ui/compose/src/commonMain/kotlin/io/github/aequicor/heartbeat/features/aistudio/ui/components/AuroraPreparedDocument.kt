package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyAlignment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyInline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val SelectionBlockAnnotation = "AuroraSelectionBlock"
internal const val InlineCodeAnnotation = "AuroraInlineCode"

@Composable
@ReadOnlyComposable
internal fun auroraCodeFontFamily(): FontFamily = HbTypography.Code.fontFamily ?: FontFamily.Monospace

@Composable
@Suppress("InjectDispatcher") // The composition owns preparation of its styled document.
internal fun rememberPreparedDocument(
    document: ReplyDocument,
    monospace: FontFamily,
    requireCurrent: Boolean = false,
): PreparedDocument? {
    val ink = currentAuroraRichInk()
    val revision = DocumentRevision(document)
    var ready by remember(ink) { mutableStateOf<Pair<DocumentRevision, PreparedDocument>?>(null) }
    LaunchedEffect(revision, monospace, ink) {
        val previous = ready?.second?.takeIf { it.monospace == monospace && it.ink == ink }?.blocks.orEmpty()
        val prepared = withContext(Dispatchers.Default) { document.prepareRichDocument(monospace, previous, ink) }
        ready = revision to prepared
    }
    val (styledRevision, prepared) = ready ?: return null
    return prepared.takeIf { !requireCurrent || styledRevision == revision && it.monospace == monospace }
}

private class DocumentRevision(private val document: ReplyDocument) {
    override fun equals(other: Any?) = other is DocumentRevision && document === other.document

    override fun hashCode() = 0
}

internal class PreparedDocument(
    val monospace: FontFamily,
    val ink: AuroraRichInk,
    val blocks: List<PreparedBlock>,
) {
    fun throughSelection(selected: List<AnnotatedString>): PreparedDocument {
        var lastSelectedId = Int.MIN_VALUE
        for (fragment in selected) {
            val id = fragment.getStringAnnotations(SelectionBlockAnnotation, 0, fragment.length)
                .firstOrNull()?.item?.toIntOrNull() ?: return this
            lastSelectedId = maxOf(lastSelectedId, id)
        }
        val prefix = blocks.takeWhile { it.source.id <= lastSelectedId }
        return if (prefix.isEmpty()) this else PreparedDocument(monospace, ink, prefix)
    }

    fun appendNewBlocks(latest: PreparedDocument?): PreparedDocument {
        val lastPinnedId = blocks.lastOrNull()?.source?.id
        // Keep the existing section under selection. Only independently addressable blocks follow it.
        val newBlocks = if (latest != null && latest.monospace == monospace && lastPinnedId != null) {
            latest.blocks.dropWhile { it.source.id <= lastPinnedId }
        } else listOf()
        return if (newBlocks.isEmpty()) this else PreparedDocument(monospace, ink, blocks + newBlocks)
    }
}

internal class PreparedBlock(
    val source: ReplyBlock,
    val text: AnnotatedString = AnnotatedString(""),
    val children: List<List<PreparedBlock>> = listOf(),
    val table: PreparedTable? = null,
    val code: AuroraPreparedCode? = null,
    val codeHeading: String? = null,
    val listLabels: List<String> = listOf(),
    val listRows: List<ComposerListItem?> = listOf(),
) {
    val hasOwnViewport: Boolean =
        source is ReplyBlock.Code || source is ReplyBlock.Diagram || source is ReplyBlock.Table
}

internal class PreparedTable(
    val header: List<AnnotatedString>,
    val rows: List<List<AnnotatedString>>,
    val alignments: List<ReplyAlignment>,
) {
    fun clipboardText() = (listOf(header) + rows).joinToString("\n") { row ->
        row.joinToString("\t") { it.text }
    }

    companion object {
        suspend fun prepare(
            table: ReplyBlock.Table, monospace: FontFamily, owner: Int, ink: AuroraRichInk,
        ): PreparedTable? {
            if (table.header.isEmpty()) return null
            val context = currentCoroutineContext()
            val header = table.header.map { prepareText(it, monospace, owner, ink) }
            val rows = table.rows.map { row ->
                context.ensureActive()
                row.map { spans -> prepareText(spans, monospace, owner, ink) }
            }
            return PreparedTable(header, rows, table.alignments)
        }
    }
}

internal suspend fun ReplyDocument.prepareRichDocument(
    monospace: FontFamily,
    previous: List<PreparedBlock> = listOf(),
    ink: AuroraRichInk = MessageRichInk,
    userMarkdown: String? = null,
): PreparedDocument {
    val visible = if (userMarkdown == null) blocks else blocks.userListParagraphs(userMarkdown)
    return PreparedDocument(monospace, ink, prepareBlocks(visible, previous, monospace, ink, userMarkdown))
}

private suspend fun prepareBlocks(
    blocks: List<ReplyBlock>,
    previous: List<PreparedBlock>,
    monospace: FontFamily,
    ink: AuroraRichInk,
    userMarkdown: String?,
    selectionOwner: Int? = null,
    listLevel: Int = 0,
    listRow: ComposerListItem? = null,
): List<PreparedBlock> {
    val context = currentCoroutineContext()
    val byId by lazy(LazyThreadSafetyMode.NONE) { previous.associateBy { it.source.id } }
    return blocks.mapIndexedNotNull { index, block ->
        context.ensureActive()
        val prior = previous.getOrNull(index)?.takeIf { it.source.id == block.id } ?: byId[block.id]
        if (prior?.source === block) return@mapIndexedNotNull prior
        val owner = selectionOwner ?: block.id
        when (block) {
            is ReplyBlock.Paragraph -> {
                val text = buildAnnotatedString {
                    block.lines.forEachIndexed { lineIndex, spans ->
                        context.ensureActive()
                        if (lineIndex > 0) append('\n')
                        appendReplySpans(spans, monospace, ink)
                    }
                    addStringAnnotation(SelectionBlockAnnotation, owner.toString(), 0, length)
                }
                val item = listRow.takeIf { index == 0 }
                if (text.isEmpty()) null else PreparedBlock(block, text = text.withListBody(item))
            }
            is ReplyBlock.Heading -> PreparedBlock(block, text = prepareText(block.text, monospace, owner, ink))
            is ReplyBlock.Quote -> PreparedBlock(
                block,
                children = listOf(
                    prepareBlocks(
                        block.blocks, prior?.children?.firstOrNull().orEmpty(), monospace, ink, userMarkdown, owner,
                        listLevel,
                    ),
                ),
            )
            is ReplyBlock.ListBlock -> {
                val rows = userMarkdown?.let { block.listRows(it) }.orEmpty()
                PreparedBlock(
                    block,
                    listLabels = block.markerLabels(rows, listLevel),
                    listRows = rows,
                    children = block.items.mapIndexed { itemIndex, item ->
                        prepareBlocks(
                            item, prior?.children?.getOrNull(itemIndex).orEmpty(), monospace, ink, userMarkdown, owner,
                            listLevel + 1, rows.getOrNull(itemIndex),
                        )
                    },
                )
            }
            is ReplyBlock.Table -> PreparedTable.prepare(block, monospace, owner, ink)?.let {
                PreparedBlock(block, table = it)
            }
            is ReplyBlock.Code -> {
                val shown = userMarkdown?.let(block::withOpeningLineCode) ?: block
                PreparedBlock(
                    shown,
                    code = prepareAuroraCode(shown.source, shown.lines, prior?.code, ink.syntax),
                    codeHeading = userMarkdown?.let(shown::openingFenceInfo),
                )
            }
            else -> PreparedBlock(block)
        }
    }
}

private fun prepareText(
    spans: List<ReplyInline>, monospace: FontFamily, owner: Int, ink: AuroraRichInk,
): AnnotatedString = buildAnnotatedString {
    appendReplySpans(spans, monospace, ink)
    addStringAnnotation(SelectionBlockAnnotation, owner.toString(), 0, length)
}

private val safeLinkPrefixes = listOf("https://", "http://", "mailto:")

internal fun ReplyInline.safeUrl(): String? = url?.takeIf { candidate ->
    !candidate.any(Char::isISOControl) && safeLinkPrefixes.any { candidate.startsWith(it, ignoreCase = true) }
}

@Suppress("CyclomaticComplexMethod")
private fun AnnotatedString.Builder.appendReplySpans(
    spans: List<ReplyInline>, monospace: FontFamily, ink: AuroraRichInk,
) {
    for (span in spans) {
        val start = length
        if (span.attachmentReference || span.promptSnippet) {
            val target = span.linkTarget
            if (target == null) {
                appendPromptLinkLabel(span.text)
            } else {
                withLink(LinkAnnotation.Url(target, TextLinkStyles(style = SpanStyle()))) {
                    appendPromptLinkLabel(span.text)
                }
            }
            span.originalRange?.let { addReferenceOffsets(it.first, it.last + 1, start, length) }
            continue
        }
        if (!span.hasInlineStyle) {
            append(span.text)
            span.originalRange?.let { addReferenceOffsets(it.first, it.last + 1, start, length) }
            continue
        }
        val url = span.safeUrl()
        withStyle(span.replyInlineSpanStyle(monospace)) {
            if (url == null) append(span.text) else withLink(linkForSpan(url, span.strike, ink)) { append(span.text) }
        }
        span.originalRange?.let { addReferenceOffsets(it.first, it.last + 1, start, length) }
        if (span.code && start < length) addStringAnnotation(InlineCodeAnnotation, "", start, length)
    }
}

internal val ReplyInline.hasInlineStyle: Boolean
    get() = bold || italic || strike || code || url != null

internal fun ReplyInline.replyInlineSpanStyle(monospace: FontFamily) = SpanStyle(
    fontWeight = if (bold) FontWeight.SemiBold else null,
    fontStyle = if (italic) FontStyle.Italic else null,
    fontFamily = if (code) monospace else null,
    textDecoration = if (strike) TextDecoration.LineThrough else null,
)

/** In the editor a link is editable text, with the same resting style as the clickable message link. */
internal fun ReplyInline.composerSpanStyle(monospace: FontFamily, ink: AuroraRichInk): SpanStyle {
    val base = replyInlineSpanStyle(monospace)
    return if (safeUrl() == null) base else base.merge(linkStyle(strike, ink))
}

private fun linkStyle(strike: Boolean, ink: AuroraRichInk): SpanStyle {
    val underline = if (strike) {
        TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
    } else {
        TextDecoration.Underline
    }
    return SpanStyle(color = ink.link, textDecoration = underline)
}

private fun linkForSpan(url: String, strike: Boolean, ink: AuroraRichInk): LinkAnnotation.Url {
    return LinkAnnotation.Url(
        url,
        TextLinkStyles(
            style = linkStyle(strike, ink),
            focusedStyle = SpanStyle(background = ink.linkFocus),
            hoveredStyle = SpanStyle(background = ink.linkHover),
        ),
    )
}

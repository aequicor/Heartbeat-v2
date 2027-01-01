package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraMessageReference
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraMessageReference.Format
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraMessageReference.Fragment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.LocalPromptLink
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_reference_close
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_reference_file
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_reference_quote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.QuoteLayout as Quote
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraReplyReference(
    reference: AuroraMessageReference,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
) {
    val workspaceShapes = WorkspaceShapes.current
    Row(modifier.fillMaxWidth().referenceAccent(reference.accent).padding(start = Layout.ContentInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        Row(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "К источнику ответа", onClick = onOpen)
                .semantics { contentDescription = reference.accessibleSource },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            reference.attachments.firstNotNullOfOrNull { it.image }?.let {
                AuroraAttachmentThumbnail(it,
                    Modifier.size(Quote.DraftTile).clip(workspaceShapes.rounded(Quote.TileRadius))) {}
            }
            KitText(
                referencePreview(reference, reference.replyPreviewFragment), style = auroraMessageStyle(),
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            AuroraReferenceMark(reference.accent,
                Modifier.align(Alignment.Top).padding(top = Quote.AccentTop, end = Layout.SmallGap))
        }
        if (onRemove != null) {
            AuroraReferenceButton("Удалить ответ", onRemove) {
                AuroraReferenceIcon(Res.drawable.chat_reference_close, Modifier.size(Layout.Glyph))
            }
        }
    }
}

@Composable
internal fun AuroraQuoteReference(
    reference: AuroraMessageReference,
    touch: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val screenQuoteRoles = Quote.current
    var expanded by remember(reference) { mutableStateOf(false) }
    var canExpand by remember(reference) { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hover by interactions.collectIsHoveredAsState()
    val focus by interactions.collectIsFocusedAsState()
    val showFocus = focus && HbFocusIndication.keyboardNavigation
    val surface = when {
        reference.isUser && showFocus -> screenQuoteRoles.UserFocus
        reference.isUser && hover -> screenQuoteRoles.UserHover
        reference.isUser -> screenQuoteRoles.UserFill
        showFocus -> screenQuoteRoles.ReplyFocus
        hover -> screenQuoteRoles.ReplyHover
        else -> screenQuoteRoles.ReplyFill
    }
    Row(
        modifier.fillMaxWidth().clip(workspaceShapes.rounded(Quote.CardRadius))
            .background(if (selected) LocalTextSelectionColors.current.backgroundColor.compositeOver(surface) else surface)
            .semantics { if (selected) this.selected = true }
            .referenceAccent(reference.accent).padding(start = Layout.ControlGap, end = Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).clickable(
                interactionSource = interactions, indication = LocalIndication.current,
                role = Role.Button, onClickLabel = "К источнику цитаты", onClick = onOpen,
            ).semantics { contentDescription = reference.accessibleSource }.padding(vertical = Quote.ContentInset),
            verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        ) {
            if (expanded) {
                CompositionLocalProvider(LocalAuroraReferenceRegion provides null) { AuroraExpandedQuote(reference, touch) }
            } else {
                val attachment = reference.attachments.singleOrNull()?.takeIf { reference.fragments.isEmpty() }
                val preview = referencePreview(reference)
                val first = reference.fragments.firstOrNull()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    if (attachment != null) AuroraReferenceIcon(Res.drawable.chat_reference_file,
                        Modifier.size(Layout.Glyph))
                    val text = if (attachment == null) preview else AnnotatedString(listOfNotNull(attachment.name, attachment.sizeLabel)
                        .joinToString(" · "))
                    KitText(
                        text,
                        style = if (first?.format == Format.Code || first?.format == Format.Diff) {
                            HbTypography.Code.copy(color = workspaceInk.DesktopInk)
                        } else auroraMessageStyle(),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { canExpand = it.hasVisualOverflow || reference.attachments.isNotEmpty() },
                    )
                }
            }
        }
        val markLabel = when {
            expanded -> "Свернуть цитату"
            canExpand -> "Развернуть цитату"
            else -> "К источнику цитаты"
        }
        AuroraReferenceButton(
            markLabel,
            onClick = { if (expanded || canExpand) expanded = !expanded else onOpen() },
            modifier = Modifier.align(Alignment.Top),
        ) {
            AuroraReferenceMark(reference.accent)
        }
    }
}

@Composable
private fun AuroraExpandedQuote(reference: AuroraMessageReference, touch: Boolean) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val selection = rememberSelectionState()
    reference.fragments.forEach { fragment ->
        val markdown = fragment.markdown
        if (markdown != null) {
            AuroraMarkdownContent(fragment.text, markdown, selection, auroraMessageStyle(), touch)
        } else {
            KitText(
                fragment.text.referencePreviewText(),
                style = when (fragment.format) {
                    Format.Code, Format.Diff -> HbTypography.Code.copy(color = workspaceInk.DesktopInk)
                    else -> auroraMessageStyle()
                },
            )
        }
    }
    reference.attachments.forEach {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            AuroraAttachmentThumbnail(it.image, Modifier.size(Quote.Tile).clip(workspaceShapes
                .rounded(Quote.TileRadius))) {
                HbIcon(HbIconGlyph.Document, tint = reference.accent, size = Layout.Glyph)
            }
            KitText(it.name, style = auroraMessageStyle(), modifier = Modifier.heightIn(min = Quote.FileLine))
        }
    }
}

@Composable
@Suppress("InjectDispatcher") // Preview preparation follows the card's composition.
private fun referencePreview(reference: AuroraMessageReference, previewFragment: Fragment? = null): AnnotatedString {
    val raw = remember(reference, previewFragment) {
        AnnotatedString((previewFragment?.text ?: reference.preview).referencePreviewText())
    }
    val monospace = auroraCodeFontFamily()
    val ink = currentAuroraRichInk()
    val preview by key(reference, previewFragment, monospace, ink) {
        rememberLoadedState {
            val fragments = previewFragment?.let(::listOf) ?: reference.fragments
            if (fragments.none { it.markdown != null }) {
                null
            } else {
                withContext(Dispatchers.Default) {
                    val parts = fragments.map { fragment ->
                        val parsed = fragment.markdown?.document()
                        when {
                            parsed == null -> AnnotatedString(fragment.text.referencePreviewText())
                            parsed.plainText != null -> AnnotatedString(parsed.plainText.orEmpty().referencePreviewText())
                            else -> {
                                val document = parsed.prepareRichDocument(monospace, ink = ink)
                                buildAnnotatedString { appendPreviewBlocks(document.blocks) }
                            }
                        }
                    }
                    buildAnnotatedString { parts.forEach { append(it) } }
                }
            }
        }
    }
    return preview ?: raw
}

private fun AnnotatedString.Builder.appendPreviewBlocks(blocks: List<PreparedBlock>) {
    blocks.forEachIndexed { index, block ->
        if (index > 0) append('\n')
        when {
            block.text.isNotEmpty() -> append(AnnotatedString(block.text.text, block.text.spanStyles))
            block.children.isNotEmpty() -> block.children.forEachIndexed { childIndex, child ->
                if (childIndex > 0) append('\n')
                appendPreviewBlocks(child)
            }
            block.table != null -> append(block.table.clipboardText())
            else -> when (val source = block.source) {
                is ReplyBlock.Code -> append(source.source)
                is ReplyBlock.Diagram -> append(source.source)
                else -> Unit
            }
        }
    }
}

internal fun String.referencePreviewText(): String {
    val links = LocalPromptLink.findInComposer(this).iterator()
    if (!links.hasNext()) return this
    return buildString {
        var offset = 0
        while (links.hasNext()) {
            val link = links.next()
            append(this@referencePreviewText, offset, link.range.first)
            append(link.label)
            offset = link.range.last + 1
        }
        append(this@referencePreviewText, offset, this@referencePreviewText.length)
    }
}

@Composable
internal fun AuroraReferenceIcon(icon: DrawableResource, modifier: Modifier = Modifier) {
    Image(painterResource(icon), contentDescription = null, modifier = modifier)
}

@Composable
private fun AuroraReferenceMark(color: Color, modifier: Modifier = Modifier) {
    Image(painterResource(Res.drawable.chat_reference_quote), contentDescription = null,
        modifier = modifier.size(Layout.SmallGlyph), colorFilter = ColorFilter.tint(color))
}

@Composable
private fun AuroraReferenceButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    HbTooltip(label, modifier) {
        Box(
            Modifier.size(Quote.ActionTarget).clickable(indication = LocalIndication.current,
                interactionSource = null, role = Role.Button,
                onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

private val AuroraMessageReference.accent: Color
    @Composable @ReadOnlyComposable get() = if (isUser) Quote.current.UserAccent else Colors.current.Primary

private val AuroraMessageReference.accessibleSource: String
    get() = if (isUser) "Источник пользователя" else "Источник агента"

private fun Modifier.referenceAccent(color: Color) = drawBehind {
    drawRect(color, size = Size(Quote.AccentWidth.toPx(), size.height))
}

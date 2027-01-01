package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.MarkdownBlock.Picture
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.MarkdownBlock.Text
import org.intellij.markdown.MarkdownElementTypes as Element
import org.intellij.markdown.MarkdownTokenTypes as Token
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes as Gfm
import org.intellij.markdown.flavours.gfm.GFMTokenTypes as GfmToken
import org.intellij.markdown.html.entities.EntityConverter
import org.intellij.markdown.parser.LinkMap
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

private val LinkTypes = setOf(Element.INLINE_LINK, Element.SHORT_REFERENCE_LINK, Element.FULL_REFERENCE_LINK)
private const val InlineDepth = 48

// EntityConverter prepares HTML. Compose displays plain text, so undo its last escaping pass once.
private fun String.inlineText(): String = EntityConverter.replaceEntities(this, true, true)
    .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

internal class MarkdownInline(
    private val source: String,
    private val links: LinkMap,
    private val colors: ru.aequicor.uikit.workspace.AuthoringLayoutRoles = Tokens,
) {
    private val linkStyles = TextLinkStyles(
        style = SpanStyle(color = colors.HeaderGeneration, textDecoration = TextDecoration.Underline),
        focusedStyle = SpanStyle(background = colors.SelectionSurface),
        hoveredStyle = SpanStyle(color = colors.Ink, background = colors.HeaderHover),
    )

    fun read(node: ASTNode, heading: Boolean = false): List<MarkdownBlock> {
        val line = Line(heading)
        node.children.forEach { line.append(it, SpanStyle(), 0) }
        line.flush()
        return line.blocks
    }

    private fun ASTNode.raw() = source.substring(startOffset, endOffset)

    private fun destination(node: ASTNode): String? =
        if (node.type == Element.INLINE_LINK) {
            node.children.firstOrNull {
                it.type == Element.LINK_DESTINATION || it.type == Element.AUTOLINK
            }?.let { LinkMap.normalizeDestination(it.raw(), true).toString() }
        } else {
            val label = node.children.firstOrNull { it.type == Element.LINK_LABEL }
            label?.let { links.getLinkInfo(it.raw())?.destination?.toString() }
        }

    private inner class Line(private val heading: Boolean) {

        val blocks = mutableListOf<MarkdownBlock>()
        private var text = AnnotatedString.Builder()

        fun flush() {
            val content = text.toAnnotatedString()
            val first = content.indexOfFirst { !it.isWhitespace() }
            if (first >= 0) {
                val end = content.indexOfLast { !it.isWhitespace() } + 1
                blocks.add(Text(content.subSequence(first, end), heading))
            }
            text = AnnotatedString.Builder()
        }

        fun append(node: ASTNode, style: SpanStyle, depth: Int) {
            if (depth >= InlineDepth) {
                text.append(node.raw())
                return
            }
            when (node.type) {
                Element.EMPH -> format(node, style.copy(fontStyle = FontStyle.Italic), depth)
                Element.STRONG -> format(node, style.copy(fontWeight = FontWeight.SemiBold), depth)
                Gfm.STRIKETHROUGH -> format(node, style.copy(textDecoration = TextDecoration.LineThrough), depth)
                Element.CODE_SPAN -> text.withStyle(style.copy(
                    fontFamily = FontFamily.Monospace, background = colors.CodeSurface, fontSize = Tokens.CodeSize,
                )) { append(node.raw().trim('`').replace('\n', ' ')) }
                Element.IMAGE -> picture(node)
                in LinkTypes -> link(node, style, depth)
                Element.AUTOLINK, GfmToken.GFM_AUTOLINK -> {
                    val label = node.raw().removeSurrounding("<", ">")
                    val target = if (label.startsWith("www.", true)) "https://$label" else label
                    addLink(target, AnnotatedString(label, style))
                }
                Token.HARD_LINE_BREAK, Token.BLOCK_QUOTE -> Unit
                else -> text.withStyle(style) { append(node.raw().inlineText()) }
            }
        }

        private fun format(node: ASTNode, style: SpanStyle, depth: Int) {
            val markers = if (node.type == Element.EMPH) 1 else 2
            node.children.drop(markers).dropLast(markers).forEach { append(it, style, depth + 1) }
        }

        private fun link(node: ASTNode, style: SpanStyle, depth: Int) {
            val label = node.label()
            val target = destination(node)
            if (target == null || label == null) {
                text.append(node.raw())
                return
            }
            val nested = Line(heading)
            label.children.drop(1).dropLast(1).forEach { nested.append(it, style, depth + 1) }
            nested.flush()
            for (part in nested.blocks) {
                when (part) {
                    is Text -> addLink(target, part.text)
                    is Picture -> {
                        flush()
                        blocks.add(part.copy(link = target))
                    }
                    else -> Unit
                }
            }
        }

        private fun addLink(target: String, label: AnnotatedString) {
            val embedded = target.startsWith("attachment:") || target.startsWith("artifact:")
            if (embedded || MarkdownMedia.web(target) != null || MarkdownMedia.isLocal(target)) {
                text.withLink(LinkAnnotation.Url(target, linkStyles)) { append(label) }
            } else {
                text.append(label)
            }
        }

        private fun picture(node: ASTNode) {
            val ref = node.children.firstOrNull { it.type in LinkTypes }
            val target = ref?.let(::destination)
            val label = ref?.label()?.raw()?.removeSurrounding("[", "]").orEmpty()
            if (target == null) {
                text.append(node.raw())
            } else {
                flush()
                blocks.add(Picture(label.ifBlank { "Изображение" }, target))
            }
        }

        private fun ASTNode.label() = children.firstOrNull {
            it.type == Element.LINK_TEXT || it.type == Element.LINK_LABEL
        }
    }
}

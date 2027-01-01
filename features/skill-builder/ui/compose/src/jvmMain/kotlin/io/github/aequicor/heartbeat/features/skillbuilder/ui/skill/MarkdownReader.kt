package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.text.AnnotatedString
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.MarkdownBlock.Code
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.MarkdownBlock.Table
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.MarkdownBlock.Text
import kotlinx.coroutines.CancellationException
import org.intellij.markdown.MarkdownElementTypes as Element
import org.intellij.markdown.MarkdownTokenTypes as Token
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes as Gfm
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes as GfmToken
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.LinkMap
import org.intellij.markdown.parser.MarkdownParser

private const val MaxRows = 60
private const val MaxColumns = 12
private const val MaxDepth = 64

// Agents sometimes emit paths with unescaped spaces. Mask only the parser input and keep offsets
// identical so destinations, fenced code, escaped examples and visible text use the original bytes.
private val FileDestination = Regex(
    """\]\(([^()<>\r\n|"'\x60]*+(?:\([^()\r\n]*+\)[^()<>\r\n|"'\x60]*+)*+)\)""",
)

private fun String.maskPathSpaces(): String {
    if ("](" !in this || ' ' !in this) return this
    return FileDestination.replace(this) { match ->
        val path = match.groupValues[1]
        val name = path.substringBefore('#').substringAfterLast('/')
        val fileName = '.' in name && !path.endsWith(')')
        if (' ' in path && fileName && MarkdownMedia.isLocal(path)) {
            match.value.replace(' ', '_')
        } else match.value
    }
}

/** Keep generated prose, table cells and image labels on the same GFM parsing path. */
internal class MarkdownReader(
    private val source: String,
    colors: ru.aequicor.uikit.workspace.AuthoringLayoutRoles =
        ru.aequicor.uikit.workspace.AuthoringLayout,
) {

    private val root = MarkdownParser(GFMFlavourDescriptor(), false, CancellationToken.NonCancellable)
        .buildMarkdownTreeFromString(source.maskPathSpaces() as CharSequence)
    private val inline = MarkdownInline(source, LinkMap.buildLinkMap(root, source), colors)

    fun read(): List<MarkdownBlock> = buildList { blocks(root, 0) }

    private fun ASTNode.raw() = source.substring(startOffset, endOffset)

    private fun MutableList<MarkdownBlock>.blocks(parent: ASTNode, depth: Int) {
        if (depth > MaxDepth) {
            add(Text(AnnotatedString(parent.raw())))
            return
        }
        for (node in parent.children) {
            when (node.type) {
                Element.PARAGRAPH -> addAll(inline.read(node))
                Element.ATX_1, Element.ATX_2, Element.ATX_3, Element.ATX_4, Element.ATX_5, Element.ATX_6,
                Element.SETEXT_1, Element.SETEXT_2 -> node.children.filter {
                    it.type == Token.ATX_CONTENT || it.type == Token.SETEXT_CONTENT
                }.forEach { addAll(inline.read(it, heading = true)) }
                Element.ORDERED_LIST, Element.UNORDERED_LIST, Element.BLOCK_QUOTE -> blocks(node, depth + 1)
                Element.LIST_ITEM -> listItem(node, depth)
                Element.CODE_FENCE, Element.CODE_BLOCK -> add(code(node))
                Gfm.TABLE -> add(table(node))
                Element.LINK_DEFINITION, Token.BLOCK_QUOTE, Token.LIST_BULLET, Token.LIST_NUMBER, Token.EOL -> Unit
                else -> if (node.raw().isNotBlank()) add(Text(AnnotatedString(node.raw())))
            }
        }
    }

    private fun MutableList<MarkdownBlock>.listItem(node: ASTNode, depth: Int) {
        val first = size
        blocks(node, depth + 1)
        val paragraph = getOrNull(first) as? Text ?: return
        val marker = node.children.firstOrNull { it.type == Token.LIST_NUMBER }?.raw()?.trim() ?: "•"
        this[first] = paragraph.copy(text = AnnotatedString("$marker ") + paragraph.text)
    }

    private fun code(node: ASTNode): Code {
        val body = node.children.filter {
            it.type == Token.CODE_FENCE_CONTENT || it.type == Token.CODE_LINE || it.type == Token.EOL
        }.joinToString("") { it.raw() }
        return Code(body.removePrefix("\n").removeSuffix("\n"))
    }

    private fun table(node: ASTNode): MarkdownBlock {
        val rows = node.children.filter { it.type == Gfm.HEADER || it.type == Gfm.ROW }
        val columns = rows.firstOrNull()?.children?.count { it.type == GfmToken.CELL } ?: 0
        val oversized = rows.any { row -> row.children.count { it.type == GfmToken.CELL } > columns }
        if (columns !in 1..MaxColumns || rows.size > MaxRows + 1 || oversized) {
            return Text(AnnotatedString(node.raw()))
        }
        val content = rows.map { row ->
            val cells = row.children.filter { it.type == GfmToken.CELL }
            List(columns) { index -> cells.getOrNull(index)?.let { inline.read(it) }.orEmpty() }
        }
        return Table(content)
    }
}

@Suppress("TooGenericExceptionCaught")
internal fun parseMarkdown(
    value: String,
    colors: ru.aequicor.uikit.workspace.AuthoringLayoutRoles = ru.aequicor.uikit.workspace.AuthoringLayout,
): List<MarkdownBlock> = try {
    MarkdownReader(value.replace("\r\n", "\n").replace('\r', '\n'), colors).read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    // Malformed or incomplete streamed output must remain readable.
    listOf(Text(AnnotatedString(value)))
}

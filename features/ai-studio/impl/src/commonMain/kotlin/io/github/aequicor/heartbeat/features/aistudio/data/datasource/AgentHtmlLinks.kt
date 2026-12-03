package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlAttachmentMimeType
import io.github.aequicor.heartbeat.features.aistudio.domain.model.isHtmlAttachment
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

internal fun agentHtmlLinks(text: String): List<SessionContent.Resource> {
    if (!text.contains(".htm", ignoreCase = true)) return listOf()
    val root = MarkdownParser(GFMFlavourDescriptor(), false, CancellationToken.NonCancellable)
        .buildMarkdownTreeFromString(text as CharSequence)
    val nodes = ArrayDeque<ASTNode>().apply { add(root) }
    val links = linkedSetOf<String>()
    while (nodes.isNotEmpty()) {
        val node = nodes.removeLast()
        if (node.type == MarkdownElementTypes.LINK_DESTINATION) {
            val target = text.substring(node.startOffset, node.endOffset).removeSurrounding("<", ">")
            if (isHtmlAttachment(target, null) && target.isWorkspaceLink()) links.add(target)
        } else {
            nodes.addAll(node.children.asReversed())
        }
    }
    return links.map { SessionContent.Resource(it, HtmlAttachmentMimeType, null) }
}

private fun String.isWorkspaceLink(): Boolean = if (startsWith("file:", ignoreCase = true)) true
else !startsWith('#') && ':' !in this && "//" !in this

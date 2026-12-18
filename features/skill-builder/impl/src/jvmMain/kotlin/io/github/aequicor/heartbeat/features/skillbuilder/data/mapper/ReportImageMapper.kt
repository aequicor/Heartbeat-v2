package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import org.intellij.markdown.MarkdownElementTypes as Element
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.LinkMap
import org.intellij.markdown.parser.MarkdownParser

private const val MaxIllustrationBytes = 16 * 1024 * 1024

/** Explicitly selected files are decoded once. Only the normalized PNG enters the report. */
@Suppress("TooGenericExceptionCaught") // File and codec exceptions may disclose local paths.
internal fun String.toReportIllustration(): String = try {
    val path = Path.of(this)
    require(path.isAbsolute && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
    val bytes = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(MaxIllustrationBytes + 1) }
    require(bytes.size in 1..MaxIllustrationBytes)
    bytes.toReportPng()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (cause: Exception) {
    throw IllegalStateException("Не удалось прочитать изображение. Выберите локальный файл до 16 МиБ.", cause)
}

/** Capture on the caller's IO dispatcher while the assessed checkout still exists. */
internal object ReportImageMapper {

    private const val MaxSourceBytes = 32 * 1024 * 1024
    private const val MaxEncoded = MaxSourceBytes * 4 / 3 + 4
    private const val MaxPathLength = 8192
    private const val MaxDepth = 64
    private val ImageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val LinkTypes = setOf(Element.INLINE_LINK, Element.SHORT_REFERENCE_LINK, Element.FULL_REFERENCE_LINK)

    fun capture(
        markdown: String,
        directory: String,
        artifacts: Map<String, String> = mapOf(),
    ): Map<String, String> {
        if (markdown.isBlank()) return mapOf()
        val source = markdown.replace("\r\n", "\n").replace('\r', '\n')
        val targets = safely { destinations(source, artifacts.keys) }.orEmpty()
        return targets.associateWith { target ->
            val encoded = artifacts[target]
            val embedded = encoded?.let { safely { fromSession(it) } }
            // A missing image must never be replaced by a later repeat reusing the same path.
            embedded ?: safely { read(target, directory) }.orEmpty()
        }
    }

    private fun fromSession(encoded: String): String {
        require(encoded.length <= MaxEncoded)
        return Base64.getDecoder().decode(encoded).toReportPng()
    }

    private fun read(target: String, directory: String): String? {
        val path = resolveReportImage(target, directory) ?: return null
        require(Files.size(path) in 1..MaxSourceBytes.toLong())
        val bytes = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(MaxSourceBytes + 1) }
        require(bytes.size in 1..MaxSourceBytes)
        return bytes.toReportPng()
    }

    private fun destinations(source: String, artifacts: Set<String>): Set<String> {
        val root = MarkdownParser(GFMFlavourDescriptor(), false, CancellationToken.NonCancellable)
            .buildMarkdownTreeFromString(source.maskPathSpaces() as CharSequence)
        val links = LinkMap.buildLinkMap(root, source)
        val targets = linkedSetOf<String>()

        fun visit(node: ASTNode, depth: Int, picture: Boolean) {
            if (depth > MaxDepth) return
            when (node.type) {
                Element.CODE_SPAN, Element.CODE_BLOCK, Element.CODE_FENCE, Element.LINK_DEFINITION -> Unit
                in LinkTypes -> {
                    val target = destination(node, source, links)
                    if (target != null && (target in artifacts || eligible(target, picture))) {
                        targets.add(target)
                    }
                    // A linked thumbnail may refer to a separate full-size screenshot.
                    node.children.filter { it.type == Element.LINK_TEXT }.forEach { visit(it, depth + 1, false) }
                }
                else -> node.children.forEach { visit(it, depth + 1, node.type == Element.IMAGE) }
            }
        }
        visit(root, 0, false)
        return targets
    }

    private fun destination(node: ASTNode, source: String, links: LinkMap): String? {
        fun ASTNode.raw() = source.substring(startOffset, endOffset)
        return if (node.type == Element.INLINE_LINK) {
            node.children.firstOrNull {
                it.type == Element.LINK_DESTINATION || it.type == Element.AUTOLINK
            }?.let { LinkMap.normalizeDestination(it.raw(), true).toString() }
        } else {
            val label = node.children.firstOrNull { it.type == Element.LINK_LABEL }
            label?.let { links.getLinkInfo(it.raw())?.destination?.toString() }
        }
    }

    private fun eligible(target: String, picture: Boolean): Boolean {
        val scheme = target.substringBefore(':', "").lowercase()
        if (target.length > MaxPathLength || scheme in setOf("http", "https", "data")) return false
        val name = safely { localPath(target)?.fileName?.toString() }
            ?: target.substringBefore('#').substringBefore('?')
        return picture || name.substringAfterLast('.', "").lowercase() in ImageExtensions
    }

    private fun resolve(target: String, directory: String): Path? = resolveReportImage(target, directory)

    private fun localPath(target: String): Path? = reportImageLocalPath(target)

    private val FileDestination = Regex(
        """\]\(([^()<>\r\n|"'\x60]*+(?:\([^()\r\n]*+\)[^()<>\r\n|"'\x60]*+)*+)\)""",
    )

    private fun String.maskPathSpaces(): String {
        if ("](" !in this || ' ' !in this) return this
        return FileDestination.replace(this) { match ->
            val path = match.groupValues[1]
            val name = path.substringBefore('#').substringAfterLast('/')
            val fileName = '.' in name && !path.endsWith(')')
            if (' ' in path && fileName && safely { localPath(path) } != null) {
                match.value.replace(' ', '_')
            } else match.value
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private inline fun <T> safely(operation: () -> T?): T? = try {
        operation()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A damaged image or malformed link must not discard the other screenshots or the assessment.
        null
    }
}

internal fun resolveReportImage(target: String, directory: String): Path? {
    val path = reportImageLocalPath(target) ?: return null
    val project = Path.of(directory)
    val roots = buildList {
        if (project.isAbsolute) add(project.normalize())
        if (path.isAbsolute) {
            add(Path.of(System.getProperty("java.io.tmpdir")))
            System.getProperty("user.home")?.takeIf { it.isNotBlank() }?.let { home ->
                Path.of(home).takeIf { it.isAbsolute }?.let { add(it.resolve(".qwen").resolve("tmp")) }
            }
            if (File.separatorChar == '/') addAll(listOf(Path.of("/tmp"), Path.of("/private/tmp")))
        }
    }
    return roots.firstNotNullOfOrNull { root ->
        val candidate = root.resolve(path)
        if (!candidate.startsWith(root)) return@firstNotNullOfOrNull null
        val actual = candidate.toRealPath()
        actual.takeIf { it.startsWith(root.toRealPath()) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
    }
}

private fun reportImageLocalPath(target: String): Path? {
    if (target.startsWith("data:", true) || target.isBlank() || target.any(Char::isISOControl)) return null
    val raw = target.substringBefore('#').substringBefore('?')
    val fileUri = raw.startsWith("file:", ignoreCase = true)
    val decoded = if (fileUri) {
        val uri = URI.create(raw.replace(" ", "%20"))
        require(uri.rawAuthority == null)
        requireNotNull(uri.path).removePrefixForWindowsInReport()
    } else {
        URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8)
    }
    require(decoded.isNotBlank() && decoded.none(Char::isISOControl))
    require(!decoded.replace('\\', '/').startsWith("//"))
    val local = Path.of(decoded)
    require(local.none { ':' in it.toString() || it.toString() == ".." })
    require(local.isAbsolute || (!fileUri && local.root == null))
    return local.normalize().takeIf { it.fileName?.toString()?.isNotBlank() == true }
}

private fun String.removePrefixForWindowsInReport(): String =
    if (File.separatorChar == '\\' && Regex("^/[a-zA-Z]:/").containsMatchIn(this)) drop(1) else this

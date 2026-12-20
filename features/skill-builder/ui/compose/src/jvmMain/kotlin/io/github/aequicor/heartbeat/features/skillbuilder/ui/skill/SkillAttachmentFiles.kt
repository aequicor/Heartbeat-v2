package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import java.awt.Image
import java.awt.image.BufferedImage
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import kotlin.math.roundToLong
import kotlin.uuid.Uuid
import org.jetbrains.skia.Image as SkiaImage

private const val MaxPreviewBytes = 32 * 1024 * 1024
private val FileExtension = Regex("[a-z0-9]{1,16}")
private val ClipboardFolder = Regex("clipboard-(\\d+)")

@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val LocalSkillAttachmentFiles = staticCompositionLocalOf<SkillAttachmentFiles?> { null }

/**
 * Owns the managed copies selected, pasted or dropped into skill wizard inputs.
 * Paths are stored relative to the shared application attachments directory so records survive
 * restarts and can be read by the feature data sources.
 */
@Suppress("TooManyFunctions", "TooGenericExceptionCaught") // One adapter owns managed copies, previews and naming.
internal class SkillAttachmentFiles(dataDirectory: Path) {

    private val attachments = dataDirectory.toAbsolutePath().normalize().resolve("attachments").normalize()
    private val root = attachments.resolve("skill-builder").normalize()

    fun import(reference: String, scope: String, clipboardImage: Boolean = false): PromptAttachment {
        val source = sourcePath(reference)
        require(Files.isRegularFile(source)) { "Выберите файл, а не папку." }
        val base = root.resolve(scopeDirectory(scope))
        Files.createDirectories(base)
        return if (clipboardImage) {
            importClipboardFile(source, base)
        } else {
            importFile(source, base)
        }
    }

    fun importClipboardImage(image: Image, scope: String): PromptAttachment {
        val directory = Files.createTempDirectory("heartbeat-skill-clipboard-")
        val file = directory.resolve("clipboard.png")
        try {
            val buffered = image.toBufferedImage()
            check(ImageIO.write(buffered, "png", file.toFile())) {
                "Не удалось сохранить изображение из буфера обмена."
            }
            return import(file.toString(), scope, clipboardImage = true)
        } finally {
            runCatching { Files.deleteIfExists(file) }
            runCatching { Files.deleteIfExists(directory) }
        }
    }

    fun discard(attachment: PromptAttachment) {
        val file = runCatching { resolve(attachment) }.getOrNull() ?: return
        runCatching { Files.deleteIfExists(file) }
        var directory = file.parent
        while (directory != null && directory.startsWith(root) && directory != root) {
            val deleted = runCatching {
                if (Files.isDirectory(directory) && Files.list(directory).use { !it.findAny().isPresent }) {
                    Files.deleteIfExists(directory)
                    true
                } else false
            }.getOrDefault(false)
            if (!deleted) break
            directory = directory.parent
        }
    }

    fun readBytes(attachment: PromptAttachment, maxBytes: Int = MaxPreviewBytes): ByteArray? {
        val file = runCatching { resolve(attachment) }.getOrNull() ?: return null
        return runCatching {
            if (Files.isRegularFile(file) && Files.size(file) <= maxBytes.toLong()) Files.readAllBytes(file) else null
        }.getOrNull()
    }

    fun decodeImage(attachment: PromptAttachment): ImageBitmap? =
        if (!attachment.isImage()) null else readBytes(attachment)?.let { bytes ->
            runCatching { SkiaImage.makeFromEncoded(bytes).use { it.toComposeImageBitmap() } }.getOrNull()
        }

    fun resolve(attachment: PromptAttachment): Path {
        val relative = Path.of(attachment.managedPath)
        val segments = relative.map { it.toString() }
        require(!relative.isAbsolute && segments.none { it.isEmpty() || it == "." || it == ".." }) {
            "Некорректный путь вложения."
        }
        require(segments.firstOrNull() == "skill-builder") { "Некорректный путь вложения." }
        val file = attachments.resolve(relative).normalize()
        require(file.startsWith(root)) { "Некорректный путь вложения." }
        return file
    }

    private fun importFile(source: Path, base: Path): PromptAttachment {
        val id = Uuid.random().toString()
        val directory = base.resolve(id)
        Files.createDirectory(directory)
        val name = source.fileName?.toString()?.takeIf { it.isNotBlank() } ?: "attachment"
        val extension = name.substringAfterLast('.', "").lowercase().takeIf(FileExtension::matches)
        val target = directory.resolve(extension?.let { "attachment.$it" } ?: "attachment")
        try {
            copy(source, target)
        } catch (failure: Exception) {
            runCatching { Files.deleteIfExists(directory.resolve(".partial")) }
            runCatching { Files.deleteIfExists(target) }
            runCatching { Files.deleteIfExists(directory) }
            throw failure
        }
        return PromptAttachment(
            id = id,
            name = name,
            mimeType = mimeType(source, name),
            sizeBytes = Files.size(target),
            managedPath = managedPath(target),
        )
    }

    private fun importClipboardFile(source: Path, base: Path): PromptAttachment {
        var index = nextClipboardIndex(base)
        var directory: Path
        while (true) {
            directory = base.resolve("clipboard-$index")
            try {
                Files.createDirectory(directory)
                break
            } catch (_: java.nio.file.FileAlreadyExistsException) {
                index++
            }
        }
        val name = "clipboard-$index.png"
        val target = directory.resolve(name)
        try {
            copy(source, target)
        } catch (failure: Exception) {
            runCatching { Files.deleteIfExists(directory.resolve(".partial")) }
            runCatching { Files.deleteIfExists(target) }
            runCatching { Files.deleteIfExists(directory) }
            throw failure
        }
        return PromptAttachment(
            id = Uuid.random().toString(),
            name = name,
            mimeType = "image/png",
            sizeBytes = Files.size(target),
            managedPath = managedPath(target),
        )
    }

    private fun nextClipboardIndex(base: Path): Int {
        val used = Files.newDirectoryStream(base).use { entries ->
            entries.mapNotNull { entry ->
                ClipboardFolder.matchEntire(entry.fileName.toString())?.groupValues?.get(1)?.toIntOrNull()
            }.toList()
        }
        return (used.maxOrNull() ?: 0) + 1
    }

    @Suppress("TooGenericExceptionCaught") // Filesystem failures are platform-specific and reported by the editor.
    private fun copy(source: Path, target: Path) {
        val partial = target.parent.resolve(".partial")
        try {
            Files.newInputStream(source).use { input ->
                Files.newOutputStream(partial).use { output -> input.copyTo(output) }
            }
            try {
                Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(partial, target)
            }
        } catch (failure: Exception) {
            runCatching { Files.deleteIfExists(partial) }
            throw failure
        }
    }

    private fun managedPath(target: Path): String =
        attachments.relativize(target).map { it.toString() }.joinToString("/")

    private fun sourcePath(reference: String): Path {
        val path = if (reference.startsWith("file:", ignoreCase = true)) {
            Path.of(URI(reference))
        } else {
            Path.of(reference)
        }
        return path.toAbsolutePath().normalize()
    }

    private fun mimeType(source: Path, name: String): String? {
        val probed = runCatching { Files.probeContentType(source) }.getOrNull()
            ?.substringBefore(';')?.trim()?.lowercase()?.takeIf(String::isNotBlank)
        if (probed != null && probed != "application/octet-stream") return probed
        val extension = name.substringAfterLast('.', "").lowercase()
        return MimeTypesByExtension[extension] ?: probed
    }
}

internal fun PromptAttachment.isImage(): Boolean =
    mimeType?.startsWith("image/", ignoreCase = true) == true ||
        name.substringAfterLast('.', "").lowercase() in ImageExtensions

internal fun PromptAttachment.typeAndSize(): String {
    val type = name.substringAfterLast('.', "").uppercase()
        .ifBlank { mimeType.orEmpty().substringBefore('/') }
        .ifBlank { "Файл" }
    return "$type · ${formatAttachmentSize(sizeBytes)}"
}

internal fun formatAttachmentSize(bytes: Long): String = when {
    bytes < BytesPerKibibyte -> "$bytes Б"
    bytes < BytesPerMebibyte -> "${fractionalSize(bytes.toDouble() / BytesPerKibibyte)} КБ"
    else -> "${fractionalSize(bytes.toDouble() / BytesPerMebibyte)} МБ"
}

private fun fractionalSize(value: Double): String {
    val tenths = (value * SizeTenths).roundToLong()
    val integer = tenths / SizeTenths.toLong()
    val fractional = tenths % SizeTenths.toLong()
    return if (fractional == 0L) "$integer" else "$integer,$fractional"
}

private fun scopeDirectory(scope: String): String {
    val safe = scope.map { char ->
        if (char.isLetterOrDigit() || char == '-' || char == '_') char else '_'
    }.joinToString("")
    return safe.ifBlank { "scope" }
}

private const val SizeTenths = 10
private const val BytesPerKibibyte = 1024L
private const val BytesPerMebibyte = BytesPerKibibyte * BytesPerKibibyte

private fun Image.toBufferedImage(): BufferedImage {
    if (this is BufferedImage) return this
    val width = getWidth(null)
    val height = getHeight(null)
    require(width > 0 && height > 0)
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    try {
        check(graphics.drawImage(this, 0, 0, null))
    } finally {
        graphics.dispose()
    }
    return image
}

private val ImageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")

private val MimeTypesByExtension = mapOf(
    "png" to "image/png",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "bmp" to "image/bmp",
    "svg" to "image/svg+xml",
    "mp3" to "audio/mpeg",
    "m4a" to "audio/mp4",
    "wav" to "audio/wav",
    "ogg" to "audio/ogg",
    "flac" to "audio/flac",
    "aac" to "audio/aac",
    "mp4" to "video/mp4",
    "mov" to "video/quicktime",
    "webm" to "video/webm",
    "mkv" to "video/x-matroska",
    "avi" to "video/x-msvideo",
    "txt" to "text/plain",
    "md" to "text/markdown",
    "markdown" to "text/markdown",
    "json" to "application/json",
    "jsonl" to "application/json",
    "xml" to "application/xml",
    "yaml" to "application/yaml",
    "yml" to "application/yaml",
    "html" to "text/html",
    "htm" to "text/html",
    "css" to "text/css",
    "csv" to "text/csv",
    "pdf" to "application/pdf",
    "zip" to "application/zip",
)

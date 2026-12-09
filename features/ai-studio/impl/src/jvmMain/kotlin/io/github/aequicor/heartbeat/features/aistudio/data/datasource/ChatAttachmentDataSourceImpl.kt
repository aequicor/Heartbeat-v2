package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okio.buffer
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.source
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

@Inject
internal class ChatAttachmentDataSourceImpl(
    dataDirectory: String,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
) : ChatAttachmentDataSource {

    private val managed = ManagedAttachmentFiles(dataDirectory.toPath() / "attachments", FileSystem.SYSTEM)

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun copyClipboard(reference: String, target: AttachmentCopyTarget): AttachmentFile =
        withContext(ioDispatcher) {
            val source = attachmentPath(reference)
            managed.store(target, source.fileName.toString(), Files.probeContentType(source), source.toUri().toASCIIString()) {
                Files.newInputStream(source).source()
            }
        }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun reference(location: AttachmentLocation): String = withContext(ioDispatcher) {
        when (location) {
            is AttachmentLocation.Original -> {
                val path = runCatching { pathOf(location.reference) }
                    .onFailure { failure ->
                        System.err.println("heartbeat.aistudio: некорректный путь вложения «${location.reference}»: ${failure.message}")
                    }
                    .getOrNull()
                path?.takeIf { it.isAbsolute }?.normalize()?.toUri()?.toASCIIString() ?: location.reference
            }
            is AttachmentLocation.ManagedCopy -> managed.path(location).toNioPath().toUri().toASCIIString()
        }
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun copyToSession(location: AttachmentLocation.ManagedCopy, target: AttachmentCopyTarget) =
        withContext(ioDispatcher) { managed.copyToSession(location, target) }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun discardCopy(location: AttachmentLocation.ManagedCopy) =
        withContext(ioDispatcher) { managed.discard(location) }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun inspect(reference: String): AttachmentFile = withContext(ioDispatcher) {
        inspectPath(attachmentPath(reference))
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun inspectLink(reference: String): AttachmentFile = withContext(ioDispatcher) {
        val path = pathOf(reference)
        require(path.isAbsolute)
        val canonical = path.toRealPath()
        if (Files.isDirectory(canonical)) inspectPath(canonical, directory = true)
        else inspectPath(attachmentPath(canonical.toString()))
    }

    private fun inspectPath(path: Path, directory: Boolean = false): AttachmentFile =
        AttachmentFile(
            id = Uuid.random().toString(),
            name = path.fileName?.toString() ?: path.toString(),
            location = AttachmentLocation.Original(path.toUri().toASCIIString()),
            mimeType = if (directory) "inode/directory" else Files.probeContentType(path),
            sizeBytes = if (directory) null else Files.size(path),
        )

    @Throwable(CancellationException::class)
    override suspend fun workspaceFileReference(
        reference: String, workingDirectory: String, includeDirectories: Boolean,
    ): String? = withContext(ioDispatcher) {
        try {
            val root = pathOf(workingDirectory).toRealPath()
            val target = pathOf(reference).takeIf(Path::isAbsolute)?.toRealPath() ?: return@withContext null
            val eligible = Files.isRegularFile(target) || includeDirectories && Files.isDirectory(target)
            target.takeIf { eligible && it.startsWith(root) }
                ?.toUri()?.toASCIIString()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun read(reference: String, maxBytes: Int): Pair<String, ByteArray> = withContext(ioDispatcher) {
        val path = attachmentPath(reference)
        path.fileName.toString() to Files.newInputStream(path).source().buffer().use { it.readAttachmentBytes(maxBytes) }
    }

    @Throwable(DiagramSourceSaveException::class, CancellationException::class)
    override suspend fun replaceDiagramSource(
        location: AttachmentLocation,
        expected: DiagramSourceRevision,
        source: DiagramSourceRevision,
    ): Unit = withContext(ioDispatcher) {
        val path = try {
            when (location) {
                is AttachmentLocation.ManagedCopy -> managed.path(location).toNioPath()
                is AttachmentLocation.Original -> attachmentPath(location.reference)
            }.toRealPath()
        } catch (failure: Exception) {
            throw DiagramSourceSaveException.Unavailable(failure)
        }
        val writeLock = DiagramWriteLocks[Math.floorMod(path.hashCode(), DiagramWriteLocks.size)]
        writeLock.withLock {
            val temporary = try {
                Files.createTempFile(path.parent, ".heartbeat-diagram-", ".tmp")
            } catch (failure: Exception) {
                throw DiagramSourceSaveException.WriteFailed(failure)
            }
            try {
                Files.writeString(temporary, source.text)
                Files.getFileAttributeView(path, PosixFileAttributeView::class.java)?.let {
                    Files.setPosixFilePermissions(temporary, it.readAttributes().permissions())
                }
                ensureActive()
                val bytes = expected.text.encodeToByteArray()
                val matches = Files.newInputStream(path).use { input ->
                    input.readNBytes(bytes.size).contentEquals(bytes) && input.read() == -1
                }
                if (!matches) throw DiagramSourceSaveException.Conflict()
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (failure: DiagramSourceSaveException) {
                throw failure
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                throw DiagramSourceSaveException.WriteFailed(failure)
            } finally {
                runCatching { Files.deleteIfExists(temporary) }
            }
        }
    }

    private fun attachmentPath(reference: String): Path {
        val path = pathOf(reference)
        require(path.isAbsolute && Files.isRegularFile(path))
        return path.normalize()
    }

    private fun pathOf(reference: String): Path =
        if (reference.startsWith("file:", ignoreCase = true)) Path.of(URI(reference)) else Path.of(reference)

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun imageThumbnail(bytes: ByteArray, format: ChatImage, longestSide: Int): ByteArray =
        withContext(ioDispatcher) {
            if (format == ChatImage.WebP || format == ChatImage.Gif) skiaThumbnail(bytes, longestSide)
            else imageIoThumbnail(bytes, format, longestSide)
        }

    private fun imageIoThumbnail(bytes: ByteArray, format: ChatImage, longestSide: Int): ByteArray {
        val reader = ImageIO.getImageReadersByFormatName(format.extension).next()
        try {
            return MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                reader.setInput(input, false, true)
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                require(ChatImage.acceptsDimensions(width, height))
                val side = maxOf(width, height)
                // Subsampling drops pixels without averaging; keep it for oversized sources only and never
                // below twice the target, so the final shrink stays an averaging scale.
                val sample = if (width.toLong() * height > FullDecodePixels) {
                    (side + 2 * longestSide - 1) / (2 * longestSide)
                } else {
                    1
                }
                val parameters = reader.defaultReadParam.apply {
                    if (sample > 1) setSourceSubsampling(sample, sample, 0, 0)
                }
                val decoded = reader.read(0, parameters)
                val ratio = minOf(longestSide.toFloat() / width, longestSide.toFloat() / height).coerceAtMost(1f)
                val scaledWidth = (width * ratio).roundToInt().coerceAtLeast(1)
                val scaledHeight = (height * ratio).roundToInt().coerceAtLeast(1)
                val thumbnail = if (decoded.width == scaledWidth && decoded.height == scaledHeight) {
                    decoded
                } else {
                    scaleAveraging(decoded, scaledWidth, scaledHeight)
                }
                ByteArrayOutputStream().use {
                    check(ImageIO.write(thumbnail, "PNG", it))
                    it.toByteArray()
                }
            }
        } finally {
            reader.dispose()
        }
    }

    // Java2D has no area filter; halving with bilinear interpolation before the final step averages pixels
    // instead of dropping them, which is what keeps text screenshots legible in a 96 px thumbnail.
    private fun scaleAveraging(source: BufferedImage, width: Int, height: Int): BufferedImage {
        var current = source
        while (current.width / 2 >= width && current.height / 2 >= height) {
            current = scaleStep(current, current.width / 2, current.height / 2)
        }
        return scaleStep(current, width, height)
    }

    private fun scaleStep(source: BufferedImage, width: Int, height: Int): BufferedImage {
        val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = scaled.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.drawImage(source, 0, 0, width, height, null)
        } finally {
            graphics.dispose()
        }
        return scaled
    }

    // Use the viewer's codec for WebP and for GIF's logical canvas, including offset frames.
    private fun skiaThumbnail(bytes: ByteArray, longestSide: Int): ByteArray =
        Data.makeFromBytes(bytes).use { data ->
            Codec.makeFromData(data).use { codec ->
                require(ChatImage.acceptsDimensions(codec.width, codec.height))
                Bitmap().use { bitmap ->
                    check(bitmap.allocPixels(ImageInfo.makeN32Premul(codec.width, codec.height)))
                    codec.readPixels(bitmap)
                    bitmap.thumbnail(longestSide)
                }
            }
        }

    private fun Bitmap.thumbnail(longestSide: Int): ByteArray {
        val side = maxOf(width, height)
        val target = minOf(longestSide, side)
        val scaledWidth = (width * target / side).coerceAtLeast(1)
        val scaledHeight = (height * target / side).coerceAtLeast(1)
        return Image.makeFromBitmap(this).use { image ->
            Surface.makeRasterN32Premul(scaledWidth, scaledHeight).use { surface ->
                surface.canvas.drawImageRect(image, Rect.makeWH(scaledWidth.toFloat(), scaledHeight.toFloat()))
                surface.makeImageSnapshot().use { thumbnail ->
                    requireNotNull(thumbnail.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
                }
            }
        }
    }
}

private val DiagramWriteLocks = List(64) { Mutex() }

private const val FullDecodePixels = 4_194_304L

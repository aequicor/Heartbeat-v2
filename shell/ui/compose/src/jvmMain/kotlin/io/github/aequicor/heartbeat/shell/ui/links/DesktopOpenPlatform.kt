package io.github.aequicor.heartbeat.shell.ui.links

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

@Composable
internal actual fun rememberOpenPlatform(): OpenPlatform = DesktopOpenPlatform

@Suppress("InjectDispatcher") // Platform adapter created by the Compose entry point; there is no DI container here.
internal object DesktopOpenPlatform : OpenPlatform {

    private val systemName = System.getProperty("os.name").orEmpty()
    private val revealLabel = when {
        systemName.startsWith("Mac") -> "Показать в Finder"
        systemName.startsWith("Windows") -> "Показать в Проводнике"
        else -> "Показать в папке"
    }

    override fun website(url: String) = secureWebsite(url) { address, action ->
        runInterruptible(Dispatchers.IO) { DesktopHandoff.open(URI(address), action) }
    }

    override suspend fun file(file: ExternalFile): OpenPreview? = runInterruptible(Dispatchers.IO) {
        val uri = URI(file.location)
        val path = requireNotNull(DesktopHandoff.validate(uri, OpenAction.Reveal))
        val original = attributes(path)
        val sample = sample(path)
        val restricted = restricted(file, path, sample)
        val thumbnail = if (restricted) null else image(path, original.size())
        val text = if (thumbnail == null) sample.textSample() else null
        val size = displaySize(original.size())
        val detail = if (text != null || thumbnail != null || restricted) size else "$size · Нет предпросмотра"
        OpenPreview(
            name = path.fileName.toString(), location = path.toString(), detail = detail, text = text,
            image = thumbnail, revealLabel = revealLabel, revealOnly = restricted,
        ) { action ->
            runInterruptible(Dispatchers.IO) {
                val current = attributes(path)
                require(current.isRegularFile && current.fileKey() == original.fileKey())
                require(current.lastModifiedTime() == original.lastModifiedTime() && current.size() == original.size())
                val prefix = sample(path)
                require(prefix.contentEquals(sample))
                if (action != OpenAction.Reveal) require(!restricted && !restricted(file, path, prefix))
                DesktopHandoff.open(uri, action)
            }
        }
    }

    private fun attributes(path: Path): BasicFileAttributes =
        Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)

    private fun restricted(file: ExternalFile, path: Path, prefix: ByteArray): Boolean {
        val executable = !systemName.startsWith("Windows") && Files.isExecutable(path)
        val launcher = restrictedFile(path.fileName.toString(), file.mimeType, prefix)
        return file.revealOnly || executable || launcher || restrictedFile(file.name, file.mimeType, prefix)
    }

    private fun sample(path: Path): ByteArray =
        Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(PreviewBytes) }

    private fun image(path: Path, size: Long): ImageBitmap? {
        if (size !in 1..MaxImageBytes || path.toFile().extension.lowercase() !in PreviewTypes) return null
        return try {
            val bytes = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(MaxImageBytes) }
            Data.makeFromBytes(bytes).use { data ->
                Codec.makeFromData(data).use { codec ->
                    require(codec.width.toLong() * codec.height in 1..MaxImagePixels)
                }
            }
            Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

private val PreviewTypes = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
private const val PreviewBytes = 4096
private const val MaxImageBytes = 8 * 1024 * 1024
private const val MaxImagePixels = 16_000_000L

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import io.github.aequicor.heartbeat.navigation.compose.ExternalFileOpener
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class AttachmentFolderOpenerImpl(
    private val dataDirectory: String,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
) : AttachmentFolderOpener {

    private val os by lazy { System.getProperty("os.name").orEmpty() }
    private val desktop by lazy { if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null }
    private val gdbus by lazy {
        listOf(Path.of("/usr/bin/gdbus"), Path.of("/bin/gdbus")).firstOrNull(Files::isExecutable)
    }
    private val canOpenDefault by lazy { desktop?.isSupported(Desktop.Action.OPEN) == true }

    override val isAvailable: Boolean
        get() = when {
            GraphicsEnvironment.isHeadless() -> false
            desktop?.isSupported(Desktop.Action.BROWSE_FILE_DIR) == true -> true
            os.startsWith("Windows") -> true
            os.startsWith("Linux") -> gdbus != null || canOpenDefault
            else -> false
        }

    override fun canOpen(file: File): Boolean = file.hasDesktopLocation() || file.hasSnapshotContent()

    @Throwable(CancellationException::class)
    override suspend fun open(file: File, opener: ExternalFileOpener): Result<Unit> = useDesktop {
        val request = runInterruptible(ioDispatcher) {
            val path = desktopAttachmentOpenPath(dataDirectory, file)
            val canonical = path.toRealPath()
            val executable = !os.startsWith("Windows") && Files.isRegularFile(canonical) &&
                Files.isExecutable(canonical)
            val launcher = attachmentShouldReveal(file.name, file.mimeType) ||
                attachmentShouldReveal(path.fileName?.toString(), null) ||
                attachmentShouldReveal(canonical.fileName?.toString(), null)
            ExternalFile(
                canonical.toUri().toASCIIString(), file.name, file.mimeType, revealOnly = executable || launcher,
            )
        }
        opener.open(request).getOrThrow()
    }

    @Throwable(CancellationException::class)
    override suspend fun reveal(originalUri: String?, managedCopyPath: String?): Result<Unit> = useDesktop {
        runInterruptible(ioDispatcher) {
            revealPath(attachmentPathForReveal(dataDirectory, originalUri, managedCopyPath, allowDirectories = true))
        }
    }

    private fun revealPath(path: Path) {
        if (path.parent == null) {
            openDefault(path)
        } else when {
            desktop?.isSupported(Desktop.Action.BROWSE_FILE_DIR) == true ->
                checkNotNull(desktop).browseFileDirectory(path.toFile())
            os.startsWith("Windows") -> revealWindowsAttachment(path)
            os.startsWith("Linux") -> revealLinuxAttachment(path, ::selectWithLinuxFileManager, ::openDefault)
            else -> throw UnsupportedOperationException("The system file manager cannot select attachments")
        }
    }

    private fun openDefault(path: Path) {
        val system = desktop?.takeIf { canOpenDefault }
            ?: throw UnsupportedOperationException("The system has no default file opener")
        system.open(path.toFile())
    }

    private fun selectWithLinuxFileManager(path: Path) {
        val command = gdbus ?: throw UnsupportedOperationException("D-Bus file selection is unavailable")
        val process = ProcessBuilder(linuxAttachmentRevealCommand(command, path))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw IOException("The file manager could not select the attachment")
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private suspend fun useDesktop(action: suspend () -> Unit): Result<Unit> = try {
        action()
        Result.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
}

internal fun revealLinuxAttachment(path: Path, select: (Path) -> Unit, openFolder: (Path) -> Unit) =
    withAttachmentFallback({ select(path) }) { openFolder(path.parent ?: path) }

private fun withAttachmentFallback(action: () -> Unit, fallback: () -> Unit) {
    try {
        action()
    } catch (failure: Exception) {
        if (failure !is IOException && failure !is UnsupportedOperationException) throw failure
        try {
            fallback()
        } catch (fallbackFailure: Exception) {
            if (fallbackFailure !== failure) fallbackFailure.addSuppressed(failure)
            throw fallbackFailure
        }
    }
}

@Throwable(IllegalArgumentException::class, IOException::class, URISyntaxException::class, SecurityException::class)
internal fun attachmentPathForReveal(
    dataDirectory: String,
    originalUri: String?,
    managedCopyPath: String?,
    allowDirectories: Boolean = false,
): Path {
    val file = if (managedCopyPath == null) {
        val uri = URI(requireNotNull(originalUri))
        require(uri.scheme.equals("file", ignoreCase = true))
        Path.of(uri)
    } else {
        val directory = Path.of(dataDirectory).resolve("attachments").toRealPath()
        val relative = Path.of(managedCopyPath)
        require(!relative.isAbsolute && relative.none { it.toString() == ".." || it.toString() == "." })
        directory.resolve(relative).toRealPath().also {
            require(it.startsWith(directory))
        }
    }
    require(file.isAbsolute)
    val attributes = Files.readAttributes(file, BasicFileAttributes::class.java)
    require(attributes.isRegularFile || (allowDirectories && attributes.isDirectory))
    return file
}

internal fun desktopAttachmentOpenPath(dataDirectory: String, file: File): Path {
    if (file.hasSnapshotContent() && (!file.hasDesktopLocation() || file.content.isNotEmpty())) {
        val bytes = file.originalBytes()
        val directory = Files.createTempDirectory("heartbeat-open-attachment-")
        directory.toFile().deleteOnExit()
        val path = directory.resolve(attachmentExportName(file.name))
        path.toFile().deleteOnExit()
        return Files.write(path, bytes)
    }
    return attachmentPathForReveal(dataDirectory, file.originalUri, file.managedCopyPath, allowDirectories = true)
}

private fun File.hasDesktopLocation(): Boolean =
    managedCopyPath != null || originalUri?.startsWith("file:", ignoreCase = true) == true

private fun File.hasSnapshotContent(): Boolean =
    !deferredReading && (content.isNotEmpty() || sourceSizeBytes == 0L ||
        (openId == id && sourceSizeBytes == null && originalUri == null && managedCopyPath == null))

internal fun linuxAttachmentRevealCommand(gdbus: Path, path: Path): List<String> {
    val uri = path.toUri().toASCIIString().replace("'", "%27")
    return listOf(
        gdbus.toString(), "call", "--session", "--dest", "org.freedesktop.FileManager1",
        "--object-path", "/org/freedesktop/FileManager1", "--method", "org.freedesktop.FileManager1.ShowItems",
        "['$uri']", "''",
    )
}

internal fun attachmentExportName(displayName: String): String {
    val name = UnsafeFilename.replace(displayName.trim(), "_").trimEnd('.', ' ').ifBlank { "attachment" }
    if (!WindowsDeviceName.matches(name.substringBefore('.').trimEnd())) return name
    return "attachment-$name"
}

private val UnsafeFilename = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
private val WindowsDeviceName = Regex("CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]", RegexOption.IGNORE_CASE)

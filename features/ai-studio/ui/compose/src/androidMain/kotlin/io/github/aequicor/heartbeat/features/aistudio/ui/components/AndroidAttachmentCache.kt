package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File as Attachment
import java.io.File
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class AndroidAttachmentCache(private val cacheDirectory: File) {

    suspend fun stage(attachment: Attachment, source: File?): File {
        val cache = cacheDirectory.canonicalFile
        val root = File(cache, "attachment-open")
        check(root.mkdirs() || root.isDirectory)
        check(root.canonicalFile == root)
        discardExpired(root)
        val directory = File(root, UUID.randomUUID().toString())
        check(directory.mkdir())
        val destination = File(directory, cacheAttachmentName(attachment.name))
        var written = false
        try {
            if (source == null) {
                destination.writeBytes(attachment.originalBytes())
            } else {
                copyFile(source, destination)
            }
            written = true
            return destination
        } finally {
            if (!written) discard(destination)
        }
    }

    fun discard(file: File) {
        file.delete()
        file.parentFile?.delete()
    }

    private suspend fun copyFile(source: File, destination: File) {
        val caller = currentCoroutineContext()
        source.inputStream().use { input ->
            destination.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    caller.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            }
        }
    }

    private fun discardExpired(root: File) {
        val expiresBefore = System.currentTimeMillis() - CacheLifetimeMillis
        root.listFiles().orEmpty().forEach { directory ->
            if (directory.isDirectory && directory.lastModified() < expiresBefore &&
                directory.canonicalFile.parentFile == root
            ) {
                directory.listFiles().orEmpty().forEach(File::delete)
                directory.delete()
            }
        }
    }
}

internal fun Attachment.hasAndroidSnapshot(): Boolean =
    !deferredReading && (content.isNotEmpty() || originalUri == null && managedCopyPath == null &&
        (sourceSizeBytes == 0L || openId == id && sourceSizeBytes == null))

internal fun androidManagedAttachment(filesDirectory: File, relative: String): File {
    val root = androidManagedRoot(filesDirectory)
    require(relative.isNotBlank() && relative.split('/').none { it.isEmpty() || it == "." || it == ".." })
    val file = File(root, relative)
    val canonical = file.canonicalFile
    require(canonical.path.startsWith(root.path + File.separator) && canonical.isFile)
    return canonical
}

internal fun androidOriginalAttachment(file: File, appDirectory: File, filesDirectory: File): File {
    require(file.isAbsolute)
    val canonical = file.canonicalFile
    require(canonical.isFile)
    if (canonical.path.startsWith(appDirectory.canonicalPath + File.separator)) {
        require(canonical.path.startsWith(androidManagedRoot(filesDirectory).path + File.separator))
    }
    return canonical
}

private fun androidManagedRoot(filesDirectory: File): File {
    val root = File(filesDirectory.canonicalFile, "attachments")
    require(root.canonicalFile == root)
    return root
}

internal fun androidUnsupportedAttachment(name: String?, mimeType: String?): Boolean {
    val type = mimeType?.substringBefore(';')?.trim()?.lowercase()
    val apk = name.orEmpty().trimEnd('.', ' ').endsWith(".apk", ignoreCase = true)
    return attachmentShouldReveal(name, mimeType) || apk ||
        type == "application/vnd.android.package-archive" || type == "inode/directory" ||
        type == "vnd.android.document/directory"
}

private fun cacheAttachmentName(name: String): String =
    UnsafeAttachmentName.replace(name.trim(), "_").trimEnd('.', ' ').ifBlank { "attachment" }

private val UnsafeAttachmentName = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
private const val CacheLifetimeMillis = 24 * 60 * 60 * 1_000L

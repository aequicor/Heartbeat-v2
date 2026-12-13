package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File as Attachment
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import io.github.aequicor.heartbeat.navigation.compose.ExternalFileOpener
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class AttachmentFolderOpenerImpl(
    private val context: Context,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
) : AttachmentFolderOpener {

    private val exports = AndroidAttachmentCache(context.cacheDir)

    override val isAvailable: Boolean get() = false

    override fun canOpen(file: Attachment): Boolean =
        !androidUnsupportedAttachment(file.name, file.mimeType) && (
            file.hasAndroidSnapshot() || file.managedCopyPath != null ||
                file.contentUri() != null || file.originalFile() != null
            )

    @Throwable(CancellationException::class)
    override suspend fun open(file: Attachment, opener: ExternalFileOpener): Result<Unit> {
        var staged: File? = null
        return try {
            val request = withContext(ioDispatcher) { prepare(file) { staged = it } }
            currentCoroutineContext().ensureActive()
            opener.open(request).getOrThrow()
            staged = null
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        } finally {
            val unused = staged
            if (unused != null) withContext(NonCancellable + ioDispatcher) { exports.discard(unused) }
        }
    }

    override suspend fun reveal(originalUri: String?, managedCopyPath: String?): Result<Unit> =
        Result.failure(UnsupportedOperationException("No system file manager can reveal app-private attachments"))

    private suspend fun prepare(file: Attachment, onStaged: (File) -> Unit): ExternalFile {
        require(!androidUnsupportedAttachment(file.name, file.mimeType))
        val snapshot = file.hasAndroidSnapshot()
        val content = if (!snapshot && file.managedCopyPath == null) file.contentUri() else null
        if (content != null) {
            val type = context.contentResolver.getType(content)
            require(!androidUnsupportedAttachment(content.lastPathSegment, type))
            checkNotNull(context.contentResolver.openAssetFileDescriptor(content, "r")).use { }
            return ExternalFile(content.toString(), file.name, type ?: file.mimeType)
        }

        val source = if (snapshot) null else file.localSource()
        val sourceType = source?.name?.substringAfterLast('.', "")?.lowercase()?.let { extension ->
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        }
        require(!androidUnsupportedAttachment(source?.name, sourceType))
        val export = exports.stage(file, source)
        onStaged(export)
        val uri = AttachmentOpenFileProvider.uriFor(context, export)
        val type = file.mimeType?.takeUnless { it == "application/octet-stream" }
            ?: sourceType ?: context.contentResolver.getType(uri)
        require(!androidUnsupportedAttachment(export.name, type))
        return ExternalFile(uri.toString(), file.name, type)
    }

    private fun Attachment.localSource(): File = managedCopyPath?.let { androidManagedAttachment(context.filesDir, it) }
        ?: androidOriginalAttachment(
            requireNotNull(originalFile()), File(context.applicationInfo.dataDir), context.filesDir,
        )
}

private fun Attachment.contentUri(): Uri? =
    originalUri?.let(Uri::parse)
        ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && !it.authority.isNullOrEmpty() }

private fun Attachment.originalFile(): File? =
    originalUri?.let(Uri::parse)?.takeIf { it.scheme == ContentResolver.SCHEME_FILE && it.authority.isNullOrEmpty() }
        ?.path?.let(::File)?.takeIf(File::isAbsolute)

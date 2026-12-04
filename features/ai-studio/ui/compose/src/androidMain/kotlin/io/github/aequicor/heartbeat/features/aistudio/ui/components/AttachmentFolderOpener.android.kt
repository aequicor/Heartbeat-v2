package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File as Attachment
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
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
    override suspend fun open(file: Attachment): Result<Unit> = try {
        withContext(ioDispatcher) { openAttachment(file) }
        Result.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    override suspend fun reveal(originalUri: String?, managedCopyPath: String?): Result<Unit> =
        Result.failure(UnsupportedOperationException("No system file manager can reveal app-private attachments"))

    private suspend fun openAttachment(file: Attachment) {
        require(!androidUnsupportedAttachment(file.name, file.mimeType))
        val snapshot = file.hasAndroidSnapshot()
        val content = if (!snapshot && file.managedCopyPath == null) file.contentUri() else null
        if (content != null) {
            val type = context.contentResolver.getType(content)
            require(!androidUnsupportedAttachment(content.lastPathSegment, type))
            checkNotNull(context.contentResolver.openAssetFileDescriptor(content, "r")).use { }
            currentCoroutineContext().ensureActive()
            view(content, type ?: file.mimeType, file.name)
            return
        }

        val source = if (snapshot) null else file.localSource()
        val sourceType = source?.name?.substringAfterLast('.', "")?.lowercase()?.let { extension ->
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        }
        require(!androidUnsupportedAttachment(source?.name, sourceType))
        val export = exports.stage(file, source)
        var launched = false
        try {
            val uri = AttachmentOpenFileProvider.uriFor(context, export)
            val type = file.mimeType?.takeUnless { it == "application/octet-stream" }
                ?: sourceType ?: context.contentResolver.getType(uri)
            currentCoroutineContext().ensureActive()
            view(uri, type, file.name)
            launched = true
        } finally {
            if (!launched) exports.discard(export)
        }
    }

    private fun Attachment.localSource(): File = managedCopyPath?.let { androidManagedAttachment(context.filesDir, it) }
        ?: androidOriginalAttachment(
            requireNotNull(originalFile()), File(context.applicationInfo.dataDir), context.filesDir,
        )

    private fun view(uri: Uri, mimeType: String?, name: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "*/*")
            clipData = ClipData.newRawUri(name, uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }
}

private fun Attachment.contentUri(): Uri? =
    originalUri?.let(Uri::parse)
        ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && !it.authority.isNullOrEmpty() }

private fun Attachment.originalFile(): File? =
    originalUri?.let(Uri::parse)?.takeIf { it.scheme == ContentResolver.SCHEME_FILE && it.authority.isNullOrEmpty() }
        ?.path?.let(::File)?.takeIf(File::isAbsolute)

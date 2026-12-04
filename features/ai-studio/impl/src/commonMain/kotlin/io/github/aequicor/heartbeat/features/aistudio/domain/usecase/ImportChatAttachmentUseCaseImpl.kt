package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.readLinkedAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatPng
import io.github.aequicor.heartbeat.features.aistudio.domain.model.FileLinkPath
import io.github.aequicor.heartbeat.features.aistudio.domain.model.isMarkdownAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import okio.Path.Companion.toPath
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64

@Inject
internal class ImportChatAttachmentUseCaseImpl(
    private val attachments: ChatAttachmentDataSource,
    private val projects: StudioLocalProjectCatalog,
) : ImportChatAttachmentUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(reference: String, copyTarget: AttachmentCopyTarget?): Result<ChatAttachment> = runCatching {
        val file = if (copyTarget != null) attachments.copyClipboard(reference, copyTarget) else attachments.inspect(reference)
        val format = ChatImage.forMimeType(file.mimeType)
        val thumbnail = if (format != null && file.sizeBytes?.let { it <= ChatImage.MaxBytes } == true) {
            runCatching {
                val (_, bytes) = attachments.read(attachments.reference(file.location), ChatImage.MaxBytes)
                require(bytes.size <= ChatImage.MaxBytes)
                attachments.imageThumbnail(bytes, format, ChatImage.ThumbnailSize)?.let {
                    ChatPng.validate(it, thumbnail = true)
                    Base64.encode(it)
                }
            }.rethrowCancellation()
                .onFailure { failure ->
                    println("heartbeat.aistudio: не удалось создать миниатюру «${file.name}»: ${failure.message ?: failure}")
                }
                .getOrNull()
        } else null

        ChatAttachment(
            id = file.id,
            name = file.name,
            kind = when {
                format != null -> "Изображение"
                isMarkdownAttachment(file.name) -> "Markdown"
                else -> "File"
            },
            content = "",
            date = null,
            storageId = null,
            size = file.sizeBytes,
            image = format?.let { ChatAttachment.Image(it.mimeType, thumbnail) },
            mimeType = file.mimeType,
            base64Encoded = format != null || file.mimeType?.let { !it.startsWith("text/") } == true,
            source = file,
        )
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    override suspend fun readForPreview(reference: String): Result<ChatAttachment> =
        readAttachmentLink(reference, projectId = null).map(AttachmentLinkContent::file)

    @Throwable(CancellationException::class)
    override suspend fun readAttachmentLink(reference: String, projectId: String?): Result<AttachmentLinkContent> = runCatching {
        attachments.readLinkedAttachment(resolveLink(reference, projectId))
    }.rethrowCancellation()

    private suspend fun resolveLink(reference: String, projectId: String?): String {
        val target = FileLinkPath.withoutLocation(reference)
        if (target.startsWith("file:", ignoreCase = true) || target.startsWith("content:", ignoreCase = true)) {
            return target.replace(" ", "%20")
        }
        val path = FileLinkPath.normalizeSeparators(FileLinkPath.decode(target))
        if (FileLinkPath.isAbsolute(target)) return path
        require(FileLinkPath.isRelative(target) && !FileLinkPath.isAbsolute(path) &&
            !path.startsWith('/') && path.none(Char::isISOControl))
        val root = projects.directoryFor(requireNotNull(projectId)).getOrThrow()
        val candidate = root.toPath().resolve(path, normalize = true)
        return requireNotNull(attachments.workspaceFileReference(candidate.toString(), root, includeDirectories = true))
    }

    @Throwable(CancellationException::class)
    override suspend fun copyToSession(location: AttachmentLocation.ManagedCopy, target: AttachmentCopyTarget) =
        runCatching { attachments.copyToSession(location, target) }.rethrowCancellation()

    @Throwable(CancellationException::class)
    override suspend fun discard(location: AttachmentLocation.ManagedCopy) =
        runCatching { attachments.discardCopy(location) }.rethrowCancellation()

}

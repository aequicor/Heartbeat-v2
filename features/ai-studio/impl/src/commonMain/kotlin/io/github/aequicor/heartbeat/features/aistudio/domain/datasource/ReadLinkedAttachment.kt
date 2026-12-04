package io.github.aequicor.heartbeat.features.aistudio.domain.datasource

import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.attachmentLinkPreviewLimit
import io.github.aequicor.heartbeat.features.aistudio.domain.model.isMarkdownAttachment
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64

@Throwable(Exception::class, CancellationException::class)
internal suspend fun ChatAttachmentDataSource.readLinkedAttachment(reference: String): AttachmentLinkContent {
    val file = inspectLink(reference)
    val limit = attachmentLinkPreviewLimit(file.name, file.mimeType)
    val metadata = ChatAttachment(
        id = file.id,
        name = file.name,
        kind = when {
            isMarkdownAttachment(file.name) -> "Markdown"
            else -> file.name.substringAfterLast('.', "").uppercase().ifEmpty { "File" }
        },
        content = "",
        date = null,
        storageId = null,
        size = file.sizeBytes,
        mimeType = file.mimeType,
        base64Encoded = true,
        source = file,
    )
    val mime = file.mimeType.orEmpty()
    val media = mime.startsWith("image/") || mime.startsWith("audio/") || mime.startsWith("video/")
    val pdf = mime == "application/pdf" || file.name.endsWith(".pdf", ignoreCase = true)
    if (file.sizeBytes?.let { it > limit } == true || pdf || mime == "inode/directory" ||
        media && ChatImage.forMimeType(mime) == null
    ) return AttachmentLinkContent(metadata, previewAvailable = false)

    val (_, bytes) = read(reference(file.location), limit)
    if (bytes.size > limit) return AttachmentLinkContent(metadata, previewAvailable = false)
    val image = ChatImage.identify(bytes)
    val text = if (image == null && !media) {
        runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrNull()?.takeUnless { '\u0000' in it }
    } else null
    return when {
        image != null -> AttachmentLinkContent(
            metadata.copy(
                content = Base64.encode(bytes), image = ChatAttachment.Image(image.mimeType, null), mimeType = image.mimeType,
            ),
            previewAvailable = true,
        )
        text != null -> AttachmentLinkContent(metadata.copy(content = text, base64Encoded = false), previewAvailable = true)
        else -> AttachmentLinkContent(metadata, previewAvailable = false)
    }
}

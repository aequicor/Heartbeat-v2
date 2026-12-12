package io.github.aequicor.heartbeat.features.aistudio.domain.model

import io.github.aequicor.heartbeat.features.aistudio.domain.util.MaxAttachmentHtmlPreviewBytes
import io.github.aequicor.heartbeat.features.aistudio.domain.util.MaxAttachmentImagePreviewBytes

internal data class AttachmentLinkContent(val file: ChatAttachment, val previewAvailable: Boolean)

internal fun attachmentLinkPreviewLimit(name: String, mimeType: String?): Int = when {
    isHtmlAttachment(name, mimeType) -> MaxAttachmentHtmlPreviewBytes
    ChatImage.forMimeType(mimeType) != null || name.substringAfterLast('.', "").lowercase() in ImageExtensions ->
        MaxAttachmentImagePreviewBytes
    else -> ChatImage.MaxBytes
}

private val ImageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp")

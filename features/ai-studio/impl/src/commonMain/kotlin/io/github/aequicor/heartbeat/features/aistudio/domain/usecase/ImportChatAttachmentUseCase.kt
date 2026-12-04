package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface ImportChatAttachmentUseCase {

    @Throwable(CancellationException::class)
    suspend operator fun invoke(reference: String, copyTarget: AttachmentCopyTarget?): Result<ChatAttachment>

    /** Reads a local referenced file in place (no copy) with content populated, for the previewer. */
    @Throwable(CancellationException::class)
    suspend fun readForPreview(reference: String): Result<ChatAttachment>

    @Throwable(CancellationException::class)
    suspend fun readAttachmentLink(reference: String, projectId: String?): Result<AttachmentLinkContent> =
        readForPreview(reference).map { file -> AttachmentLinkContent(file, file.image != null || !file.base64Encoded) }

    @Throwable(CancellationException::class)
    suspend fun copyToSession(location: AttachmentLocation.ManagedCopy, target: AttachmentCopyTarget): Result<AttachmentLocation.ManagedCopy>

    @Throwable(CancellationException::class)
    suspend fun discard(location: AttachmentLocation.ManagedCopy): Result<Unit>
}

package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface MarkdownViewerInteractor {

    @Throwable(CancellationException::class)
    suspend fun resolveLinkedFile(sessionId: String, parentId: String, parent: AttachmentLocation?, target: String): Result<AttachmentLinkContent?>

    @Throwable(CancellationException::class)
    suspend fun saveOriginal(sessionId: String, parentId: String, source: AttachmentLocation?, expected: String, text: String): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun saveCopy(sessionId: String, parentId: String, operationId: String, name: String, text: String): Result<ChatAttachment>
}

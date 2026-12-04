package io.github.aequicor.heartbeat.features.aistudio.domain.datasource

import io.github.aequicor.heartbeat.features.aistudio.domain.exception.MarkdownViewerException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface MarkdownViewerDataSource {

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    suspend fun resolveLinkedFile(sessionId: String, parentId: String, parent: AttachmentLocation?, target: String): AttachmentLinkContent?

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    suspend fun saveOriginal(sessionId: String, parentId: String, source: AttachmentLocation?, expected: String, text: String)

    @Throwable(MarkdownViewerException::class, CancellationException::class)
    suspend fun saveCopy(sessionId: String, parentId: String, operationId: String, name: String, text: String): ChatAttachment
}

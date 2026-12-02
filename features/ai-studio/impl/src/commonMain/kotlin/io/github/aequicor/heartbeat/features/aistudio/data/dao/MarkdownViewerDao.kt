package io.github.aequicor.heartbeat.features.aistudio.data.dao

import io.github.aequicor.heartbeat.features.aistudio.data.exception.DaoException
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatEntryRecord
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface MarkdownViewerDao {

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun sessionFiles(sessionId: String): List<ChatEntryRecord.Attachment>

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun projectId(sessionId: String): String?

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun copy(sessionId: String, id: String): ChatEntryRecord.Attachment?

    @Throwable(DaoException::class, CancellationException::class)
    suspend fun registerCopy(sessionId: String, file: AttachmentFile): Boolean
}

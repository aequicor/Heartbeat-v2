package io.github.aequicor.heartbeat.features.aistudio.domain.datasource

import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface ChatAttachmentDataSource {

    @Throwable(Exception::class, CancellationException::class)
    suspend fun inspect(reference: String): AttachmentFile

    @Throwable(Exception::class, CancellationException::class)
    suspend fun inspectLink(reference: String): AttachmentFile = inspect(reference)

    @Throwable(Exception::class, CancellationException::class)
    suspend fun copyClipboard(reference: String, target: AttachmentCopyTarget): AttachmentFile

    @Throwable(Exception::class, CancellationException::class)
    suspend fun reference(location: AttachmentLocation): String

    @Throwable(Exception::class, CancellationException::class)
    suspend fun copyToSession(location: AttachmentLocation.ManagedCopy, target: AttachmentCopyTarget): AttachmentLocation.ManagedCopy

    @Throwable(Exception::class, CancellationException::class)
    suspend fun discardCopy(location: AttachmentLocation.ManagedCopy)

    @Throwable(Exception::class, CancellationException::class)
    suspend fun read(reference: String, maxBytes: Int): Pair<String, ByteArray>

    @Throwable(CancellationException::class)
    suspend fun workspaceFileReference(
        reference: String, workingDirectory: String, includeDirectories: Boolean = false,
    ): String? = null

    @Throwable(DiagramSourceSaveException::class, CancellationException::class)
    suspend fun replaceDiagramSource(
        location: AttachmentLocation,
        expected: DiagramSourceRevision,
        source: DiagramSourceRevision,
    ): Unit = throw DiagramSourceSaveException.Unavailable()

    /** Decodes the first frame and returns a PNG thumbnail. */
    @Throwable(Exception::class, CancellationException::class)
    suspend fun imageThumbnail(bytes: ByteArray, format: ChatImage, longestSide: Int): ByteArray? = null
}

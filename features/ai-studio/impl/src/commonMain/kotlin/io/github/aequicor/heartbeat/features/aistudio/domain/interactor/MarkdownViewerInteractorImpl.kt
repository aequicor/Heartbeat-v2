package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.MarkdownViewerDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.MarkdownViewerException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.isMarkdownAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class MarkdownViewerInteractorImpl(private val data: MarkdownViewerDataSource) : MarkdownViewerInteractor {

    @Throwable(CancellationException::class)
    override suspend fun resolveLinkedFile(
        sessionId: String,
        parentId: String,
        parent: AttachmentLocation?,
        target: String,
    ): Result<AttachmentLinkContent?> = runCatching {
        data.resolveLinkedFile(sessionId, parentId, parent, target)
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    override suspend fun saveOriginal(
        sessionId: String,
        parentId: String,
        source: AttachmentLocation?,
        expected: String,
        text: String,
    ): Result<Unit> = runCatching {
        data.saveOriginal(sessionId, parentId, source, expected, text)
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    override suspend fun saveCopy(
        sessionId: String,
        parentId: String,
        operationId: String,
        name: String,
        text: String,
    ): Result<ChatAttachment> = runCatching {
        val label = name.trim()
        if (!isMarkdownAttachment(label) ||
            label.length > 255 ||
            label.substringBeforeLast('.').isBlank() ||
            label.any { it.isISOControl() || it in InvalidNameCharacters } ||
            label.substringBefore('.').trim().uppercase() in ReservedNames
        ) throw MarkdownViewerException.InvalidCopyName()
        data.saveCopy(sessionId, parentId, operationId, label, text)
    }.rethrowCancellation()
}

private const val InvalidNameCharacters = "/\\:*?\"<>|"

private val ReservedNames = setOf("CON", "PRN", "AUX", "NUL") +
    (1..9).flatMap { listOf("COM$it", "LPT$it") }

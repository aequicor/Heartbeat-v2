package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface SaveDiagramSourceUseCase {

    @Throwable(CancellationException::class)
    suspend operator fun invoke(
        location: AttachmentLocation?,
        expected: DiagramSourceRevision,
        source: DiagramSourceRevision,
    ): Result<DiagramSourceRevision>
}

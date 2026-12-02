package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.DiagramSourceDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class SaveDiagramSourceUseCaseImpl(private val sources: DiagramSourceDataSource) : SaveDiagramSourceUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(
        location: AttachmentLocation?,
        expected: DiagramSourceRevision,
        source: DiagramSourceRevision,
    ): Result<DiagramSourceRevision> = runCatching {
        sources.replace(location ?: throw DiagramSourceSaveException.Unavailable(), expected, source)
        source
    }.rethrowCancellation()
}

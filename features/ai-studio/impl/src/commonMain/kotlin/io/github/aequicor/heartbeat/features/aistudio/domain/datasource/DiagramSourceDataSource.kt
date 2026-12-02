package io.github.aequicor.heartbeat.features.aistudio.domain.datasource

import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface DiagramSourceDataSource {

    @Throwable(DiagramSourceSaveException::class, CancellationException::class)
    suspend fun replace(
        location: AttachmentLocation,
        expected: DiagramSourceRevision,
        source: DiagramSourceRevision,
    )
}

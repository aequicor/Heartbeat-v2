package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.DiagramSourceDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class DiagramSourceDataSourceImpl(private val files: ChatAttachmentDataSource) : DiagramSourceDataSource {

    @Throwable(DiagramSourceSaveException::class, CancellationException::class)
    override suspend fun replace(
        location: AttachmentLocation,
        expected: DiagramSourceRevision,
        source: DiagramSourceRevision,
    ) = files.replaceDiagramSource(location, expected, source)
}

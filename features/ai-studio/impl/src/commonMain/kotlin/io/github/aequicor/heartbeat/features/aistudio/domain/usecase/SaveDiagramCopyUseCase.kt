package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import io.github.aequicor.heartbeat.features.aistudio.domain.model.EditedCopyContent
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface SaveDiagramCopyUseCase {

    @Throwable(CancellationException::class)
    suspend operator fun invoke(
        sessionId: String,
        name: String,
        description: String?,
        content: EditedCopyContent,
    ): Result<String>
}

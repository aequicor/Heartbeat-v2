package io.github.aequicor.heartbeat.features.aistudio.domain.usecase

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.EditedImageCopyDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.EditedCopyContent
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class SaveDiagramCopyUseCaseImpl(private val copies: EditedImageCopyDataSource) : SaveDiagramCopyUseCase {

    @Throwable(CancellationException::class)
    override suspend fun invoke(
        sessionId: String,
        name: String,
        description: String?,
        content: EditedCopyContent,
    ): Result<String> = runCatching {
        val label = name.trim()
        require(label.isNotEmpty() && label.none { it.isISOControl() || it == '/' || it == '\\' })
        val suffix = when (content) {
            is EditedCopyContent.PlantUml -> ".puml"
            is EditedCopyContent.Mermaid -> ".mmd"
            is EditedCopyContent.Png -> ".png"
        }
        val fileName = if (label.endsWith(suffix, ignoreCase = true)) label else label + suffix
        require(content.bytes.isNotEmpty())
        copies.saveDiagramCopy(sessionId, fileName, description?.trim()?.takeIf(String::isNotEmpty), content)
    }.rethrowCancellation()
}

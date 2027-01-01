package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageEditor
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.render
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.withLongSide
import ru.aequicor.uikit.chat.ChatFile

/** Keep temporary edited image bytes alive until the existing import operation finishes. */
@Composable
internal expect fun rememberHostedFileSource(): (List<ChatFile>) -> AttachmentImportSource

/** Match the existing attachment thumbnail budget while retaining the edited pixels. */
internal suspend fun hostedEditedThumbnail(
    image: androidx.compose.ui.graphics.ImageBitmap?,
    dispatcher: kotlinx.coroutines.CoroutineDispatcher?,
): String? {
    if (image == null || dispatcher == null) return null
    return try {
        kotlinx.coroutines.withContext(dispatcher) {
            val size = androidx.compose.ui.unit.IntSize(image.width, image.height)
            val thumbnail = io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditDocument(
                size,
                ImageEditor("", listOf()),
            ).render(image, size.withLongSide(minOf(96, maxOf(size.width, size.height))))
            kotlin.io.encoding.Base64.encode(thumbnail.encodeAttachmentPng())
        }
    } catch (cancelled: kotlin.coroutines.cancellation.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null // The existing importer can still create its own thumbnail.
    }
}

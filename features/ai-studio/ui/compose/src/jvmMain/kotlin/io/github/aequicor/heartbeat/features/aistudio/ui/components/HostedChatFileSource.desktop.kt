package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import java.nio.file.Files
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.chat.ChatFile

@Composable
internal actual fun rememberHostedFileSource(): (List<ChatFile>) -> AttachmentImportSource {
    val dispatcher = hostedAttachmentDispatchers()?.io
    return remember(dispatcher) {
        { files ->
            AttachmentImportSource { consume ->
                val worker = dispatcher ?: currentCoroutineContext()[ContinuationInterceptor] as? CoroutineDispatcher
                withContext(checkNotNull(worker)) {
                    val temporary = mutableListOf<java.nio.file.Path>()
                    val directories = mutableListOf<java.nio.file.Path>()
                    try {
                        val references = files.mapNotNull { file ->
                            file.bytes?.let { bytes ->
                                val directory = Files.createTempDirectory("heartbeat-chat-").also { directories
                                    .add(it) }
                                val name = file.name.substringAfterLast('/').substringAfterLast('\\')
                                    .takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "attachment.bin"
                                directory.resolve(name).also {
                                    temporary.add(it)
                                    Files.write(it, bytes)
                                }.toString()
                            } ?: file.originalUri
                        }
                        if (references.isNotEmpty()) consume(references)
                    } finally {
                        temporary.forEach { Files.deleteIfExists(it) }
                        directories.forEach { Files.deleteIfExists(it) }
                    }
                }
            }
        }
    }
}

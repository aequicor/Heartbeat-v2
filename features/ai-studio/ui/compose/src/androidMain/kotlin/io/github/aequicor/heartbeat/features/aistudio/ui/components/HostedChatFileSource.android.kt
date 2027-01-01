package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import java.io.File
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.chat.ChatFile

@Composable
internal actual fun rememberHostedFileSource(): (List<ChatFile>) -> AttachmentImportSource {
    val cache = LocalContext.current.cacheDir
    val dispatcher = hostedAttachmentDispatchers()?.io
    return remember(cache, dispatcher) {
        { files ->
            AttachmentImportSource { consume ->
                val worker = dispatcher ?: currentCoroutineContext()[ContinuationInterceptor] as? CoroutineDispatcher
                withContext(checkNotNull(worker)) {
                    val temporary = mutableListOf<File>()
                    try {
                        val references = files.mapNotNull { file ->
                            file.bytes?.let { bytes ->
                                val directory = File(cache, "attachment-edits")
                                check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
                                val staged = File.createTempFile("edited-", ".png", directory)
                                temporary.add(staged)
                                staged.writeBytes(bytes)
                                Uri.fromFile(staged).toString()
                            } ?: file.originalUri
                        }
                        if (references.isNotEmpty()) consume(references)
                    } finally {
                        temporary.forEach { it.delete() }
                    }
                }
            }
        }
    }
}

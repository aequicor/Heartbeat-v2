package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import java.nio.file.Files
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.ChatFileAccess
import ru.aequicor.uikit.chat.ChatServices
import ru.aequicor.uikit.chat.rememberChatFileAccess

/** Copies every selected source into the wizard's managed attachment store before exposing it. */
@Composable
internal fun rememberSkillChatServices(scopeId: String, dispatchers: SkillDispatchers): ChatServices {
    val platform = rememberChatFileAccess()
    val store = LocalSkillAttachmentFiles.current
    val scope = rememberCoroutineScope()
    val currentPlatform = rememberUpdatedState(platform)
    return remember(scopeId, store, dispatchers, scope) {
        suspend fun read(file: ChatFile): ByteArray = file.bytes ?: withContext(dispatchers.io) {
            checkNotNull(store?.readBytes(file.promptAttachment())) { "Не удалось прочитать вложение" }
        }
        val access = ChatFileAccess(
            discard = { file -> withContext(dispatchers.io) {
                if (file.originalUri != null) store?.discard(file.promptAttachment())
            } },
            pick = { importSkillFiles(currentPlatform.value.pick?.invoke().orEmpty(), store, scopeId, dispatchers) },
            paste = { importSkillFiles(currentPlatform.value.paste?.invoke().orEmpty(), store, scopeId, dispatchers) },
            read = ::read,
            save = { file -> currentPlatform.value.save?.invoke(file.copy(bytes = read(file))) },
            copy = { file -> currentPlatform.value.copy?.invoke(file.copy(bytes = read(file))) },
            dropTarget = { callback ->
                val latest = rememberUpdatedState(callback)
                currentPlatform.value.dropTarget?.invoke { incoming ->
                    scope.launch {
                        try {
                            latest.value(importSkillFiles(incoming, store, scopeId, dispatchers))
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            latest.value(incoming.map { it.copy(bytes = null, originalUri = null,
                                canLink = false, error = "Не удалось прикрепить файл.") })
                        }
                    }
                } ?: androidx.compose.ui.Modifier
            },
        )
        ChatServices(files = access)
    }
}

private suspend fun importSkillFiles(
    files: List<ChatFile>,
    store: SkillAttachmentFiles?,
    scopeId: String,
    dispatchers: SkillDispatchers,
): List<ChatFile> {
    val imported = mutableListOf<ChatFile>()
    var complete = false
    try {
        files.forEach { file ->
            imported += withContext(dispatchers.io) {
                val target = checkNotNull(store) { "Хранилище вложений недоступно" }
                val temp = if (file.bytes != null) Files.createTempFile("heartbeat-chat-", ".tmp") else null
                try {
                    if (temp != null) Files.write(temp, file.bytes)
                    val source = temp?.toString() ?: checkNotNull(file.originalUri)
                    target.import(source, scopeId).copy(
                        name = file.name, mimeType = file.mime,
                        description = file.description.takeIf(String::isNotBlank), deferred = file.deferred,
                    ).chatFile()
                } finally {
                    if (temp != null) Files.deleteIfExists(temp)
                }
            }
        }
        complete = true
        return imported
    } finally {
        if (!complete) withContext(NonCancellable + dispatchers.io) {
            imported.forEach { file -> store?.discard(file.promptAttachment()) }
        }
    }
}

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_attachment_error
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.ChatFileAccess
import ru.aequicor.uikit.chat.ChatServices
import ru.aequicor.uikit.chat.DiagramRenderer
import ru.aequicor.uikit.chat.rememberChatFileAccess

/** File IDs are scoped to a message. Resolving a historical result by file ID alone
 * can open a different revision, in particular while a message is being edited. */
internal class HostedFiles(messages: List<Screen.Message>, private val draft: List<Screen.File>) {
    private val history = messages.associateBy(Screen.Message::id)
    private val files = messages.associate { item ->
        val attached = when (item) {
            is Screen.User -> item.files
            is Screen.Reply -> listOfNotNull(item.result) + item.artifacts +
                item.steps.flatMap { step -> step.events.flatMap { it.files } }
        }
        item.id to attached.associateBy(Screen.File::id)
    }

    fun find(id: String, owner: String?): Screen.File? {
        if (owner != null) return files[owner]?.get(id)
        return draft.firstOrNull { it.id == id } ?: files.values.mapNotNull { it[id] }.singleOrNull()
    }

    fun open(ownerId: String?, file: ChatFile): AiStudioAction {
        val owner = history[ownerId] as? Screen.Reply
        return when {
            owner?.result?.id == file.id -> AiStudioAction.OpenResult(owner.id)
            owner != null && find(file.id, owner.id) != null -> AiStudioAction.OpenArtifact(owner.id, file.id)
            else -> AiStudioAction.OpenFile(find(file.id, ownerId)?.openId ?: file.id)
        }
    }

    fun save(file: ChatFile): AiStudioAction {
        val owner = history[file.ownerMessageId] as? Screen.Reply
        val result = find(file.id, file.ownerMessageId)
        return if (owner != null && result != null && owner.result?.id != file.id) {
            AiStudioAction.SaveArtifact(owner.id, file.id)
        } else AiStudioAction.SaveFile(result?.openId ?: file.id)
    }
}

@Composable
internal fun rememberHostedFiles(
    messages: List<Screen.Message>,
    attachments: List<Screen.File>,
): HostedFiles = remember(messages, attachments) { HostedFiles(messages, attachments) }

@Composable
internal fun rememberHostedDiagramRenderer(): DiagramRenderer {
    val previews = LocalDiagramPreviews.current ?: remember { AuroraDiagramPreviews() }
    return remember(previews) { DiagramRenderer { language, source -> previews.preview(language, source).bitmap } }
}

@Composable
@ReadOnlyComposable
internal fun rememberHostedReader(
    files: HostedFiles,
    platform: ChatFileAccess,
    removedLinks: Set<String> = setOf(),
): suspend (ChatFile) -> ByteArray {
    val images = LocalDraftAttachmentImageLoader.current
    val inspector = LocalAttachmentSourceInspector.current
    return { file ->
        val source = files.find(file.id, file.ownerMessageId)
        if (source == null && file.ownerMessageId == null) {
            platform.read?.invoke(file) ?: error("File content is unavailable")
        } else {
            checkNotNull(source)
            check(source.openId !in removedLinks)
            readAttachment(source, images, inspector)
        }
    }
}

private suspend fun readAttachment(
    source: Screen.File,
    images: DraftAttachmentImageLoader?,
    inspector: AttachmentSourceInspector?,
): ByteArray {
    val text = source.previewText()?.takeIf { it.isNotEmpty() || source.sourceSizeBytes == 0L }
    return source.imageBytes() ?: text?.encodeToByteArray() ?: loadImage(source, images, inspector)
}

private suspend fun loadImage(
    source: Screen.File,
    images: DraftAttachmentImageLoader?,
    inspector: AttachmentSourceInspector?,
): ByteArray {
    val remote = source.originalUri != null || source.managedCopyPath != null
    if (remote) check(inspector?.issue(source.originalUri, source.managedCopyPath) == null)
    return images?.load(source)?.getOrNull()?.imageBytes() ?: error("File content is unavailable")
}

@Composable
internal fun rememberHostedServices(
    session: HostedSession,
    files: HostedFiles,
    touch: Boolean,
): ChatServices {
    val screen = session.screen
    val platform = rememberChatFileAccess()
    return ChatServices(
        completions = rememberHostedCompletions(screen, session.id, session.dispatch),
        diagrams = rememberHostedDiagramRenderer(),
        htmlPreview = { item, area ->
            val id = item.ownerMessageId
            val source = files.find(item.id, id)
            if (id != null && source?.isHtml == true && source.openId !in screen.removedAttachmentLinks) {
                Box(area) {
                    AuroraInlineHtml(source, id, touch, screen.live?.id == id, session.dispatch)
                }
            } else {
                AuroraHeaderStorageError(stringResource(Res.string.chat_attachment_error))
            }
        },
        files = platform.copy(
            pick = platform.pick.takeIf { screen.allowsFileImport },
            paste = platform.paste.takeIf { screen.allowsFileImport },
            dropTarget = platform.dropTarget.takeIf { screen.allowsFileImport },
            read = rememberHostedReader(files, platform, screen.removedAttachmentLinks),
            open = { file -> session.dispatch(files.open(file.ownerMessageId, file)) },
            save = { file -> session.dispatch(files.save(file)) },
            copy = { file ->
                val source = files.find(file.id, file.ownerMessageId)
                session.dispatch(AiStudioAction.CopyFile(source?.openId ?: file.id))
            },
        ),
    )
}

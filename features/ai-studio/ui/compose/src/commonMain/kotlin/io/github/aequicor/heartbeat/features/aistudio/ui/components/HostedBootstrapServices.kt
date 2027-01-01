package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.ChatFileAccess
import ru.aequicor.uikit.chat.ChatServices
import ru.aequicor.uikit.chat.DiagramRenderer
import ru.aequicor.uikit.chat.rememberChatFileAccess

@Composable
internal fun hostedBootstrapServices(
    state: Screen,
    bootstrap: Screen.SessionBootstrapState,
    onAction: (AiStudioAction) -> Unit,
): ChatServices {
    val project = bootstrap.project as? Screen.SessionBootstrapState.Project.Existing
    val completions = rememberHostedCompletions(state, bootstrap.id, onAction, project?.id)
    val previews = LocalDiagramPreviews.current ?: remember { AuroraDiagramPreviews() }
    val diagrams = remember(previews) {
        DiagramRenderer { language, source -> previews.preview(language, source).bitmap }
    }
    val access = rememberChatFileAccess()
    val loader = LocalDraftAttachmentImageLoader.current
    val inspector = LocalAttachmentSourceInspector.current
    val files = access.copy(
        pick = access.pick.takeIf { state.allowsFileImport },
        paste = access.paste.takeIf { state.allowsFileImport },
        dropTarget = access.dropTarget.takeIf { state.allowsFileImport },
        read = { file -> readHostedBootstrapFile(file, bootstrap.attachments, loader, inspector, access) },
    )
    return ChatServices(completions = completions, diagrams = diagrams, files = files)
}

private suspend fun readHostedBootstrapFile(
    file: ChatFile,
    attachments: List<Screen.File>,
    loader: DraftAttachmentImageLoader?,
    inspector: AttachmentSourceInspector?,
    access: ChatFileAccess,
): ByteArray {
    val source = attachments.firstOrNull { it.id == file.id }
    return if (source == null) {
        access.read?.invoke(file) ?: error("File content is unavailable")
    } else {
        val text = source.previewText()?.takeIf { it.isNotEmpty() || source.sourceSizeBytes == 0L }
        source.imageBytes() ?: text?.encodeToByteArray() ?: loadHostedBootstrapImage(source, loader, inspector)
    }
}

private suspend fun loadHostedBootstrapImage(
    source: Screen.File,
    loader: DraftAttachmentImageLoader?,
    inspector: AttachmentSourceInspector?,
): ByteArray {
    checkNotNull(source.image) { "File content is unavailable" }
    val issue = if (source.originalUri != null || source.managedCopyPath != null) {
        inspector?.issue(source.originalUri, source.managedCopyPath)
    } else null
    return if (issue == null) loader?.load(source)?.getOrNull()?.imageBytes()
        ?: error("File content is unavailable") else error("File content is unavailable")
}

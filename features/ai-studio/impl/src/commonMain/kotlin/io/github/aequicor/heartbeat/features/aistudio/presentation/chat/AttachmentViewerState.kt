package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File

public sealed interface AttachmentViewerState {

    public data class Preview(val file: File, val copyError: Boolean = false) : AttachmentViewerState

    public data class Markdown(val document: MarkdownViewerState) : AttachmentViewerState

    public val previewFile: File?
        get() = when (this) {
            is Preview -> file
            is Markdown -> document.current.file.takeUnless { it.isMarkdown }
        }
}

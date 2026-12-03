package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File

public sealed interface AttachmentViewerState {

    public data class Preview(
        val file: File,
        val copyError: Boolean = false,
        val htmlPreviewSize: HtmlPreviewSize? = null,
    ) : AttachmentViewerState

    public data class HtmlPreviewSize(val width: Int, val height: Int)

    public data class Markdown(val document: MarkdownViewerState) : AttachmentViewerState

    public val previewFile: File?
        get() = when (this) {
            is Preview -> file
            is Markdown -> document.current.file.takeUnless { it.isMarkdown }
        }
}

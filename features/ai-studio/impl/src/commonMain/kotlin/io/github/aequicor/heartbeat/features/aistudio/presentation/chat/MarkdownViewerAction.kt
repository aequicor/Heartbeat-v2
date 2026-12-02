package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

public sealed interface MarkdownViewerAction {

    public val levelId: String? get() = null

    public data class AttachmentOpened(
        val sessionId: String?,
        val file: AiStudioScreenState.File?,
    ) : MarkdownViewerAction

    public data class SelectMode(override val levelId: String, val mode: MarkdownViewerState.Mode) : MarkdownViewerAction

    public data class Edit(override val levelId: String, val text: String) : MarkdownViewerAction

    public data class ResolvePreview(override val levelId: String, val target: String) : MarkdownViewerAction

    public data class OpenLink(override val levelId: String, val target: String, val opener: String) : MarkdownViewerAction

    public data class DiagramSourceSaved(override val levelId: String, val text: String) : MarkdownViewerAction

    public data class SaveOriginal(override val levelId: String) : MarkdownViewerAction

    public data class ShowCopy(override val levelId: String) : MarkdownViewerAction

    public data class EditCopyName(override val levelId: String, val name: String) : MarkdownViewerAction

    public data class ConfirmCopy(override val levelId: String) : MarkdownViewerAction

    public data class CloseCopy(override val levelId: String) : MarkdownViewerAction

    public data class CloseTop(override val levelId: String) : MarkdownViewerAction
}

package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File

public data class MarkdownViewerState(
    val sessionId: String,
    val levels: List<Level>,
) {

    public val current: Level get() = levels.last()

    public data class Level(
        val id: String,
        val file: File,
        val openedBy: String? = null,
        val document: Document? = null,
    )

    public data class LinkedFile(val file: File, val previewAvailable: Boolean)

    public data class Document(
        val text: String,
        val savedText: String,
        val mode: Mode = Mode.Preview,
        val saved: Boolean = false,
        val writing: Boolean = false,
        val error: String? = null,
        val copy: CopyDialog? = null,
        val links: Map<String, LinkedFile?> = emptyMap(),
    ) {

        public val dirty: Boolean get() = text != savedText
    }

    public data class CopyDialog(
        val name: String,
        val error: String? = null,
        val created: Boolean = false,
        internal val operationId: String? = null,
    )

    public enum class Mode {

        Preview,
        Split,
        Source,
    }
}

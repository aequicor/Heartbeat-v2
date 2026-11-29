package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal data class MessageEditDraft(
    val sessionId: String,
    val targetMessageId: String,
    val baseRevisionId: Long,
    val revision: String,
    val text: String,
    val body: ChatMessageBody?,
    val attachments: List<ChatAttachment>,
    val selectionStart: Int,
    val selectionEnd: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val attachmentDescriptions: Map<String, String?> = emptyMap(),
)

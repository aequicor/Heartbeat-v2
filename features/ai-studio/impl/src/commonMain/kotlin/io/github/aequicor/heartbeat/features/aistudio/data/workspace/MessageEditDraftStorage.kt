package io.github.aequicor.heartbeat.features.aistudio.data.workspace

import io.github.aequicor.heartbeat.features.aistudio.data.dto.decodeChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.data.dto.encodeChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.db.ChatDraftQueries
import io.github.aequicor.heartbeat.features.aistudio.db.ChatQueries
import io.github.aequicor.heartbeat.features.aistudio.db.SelectEditDraftFiles
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.display
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.forTurn
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

internal fun ChatDraftQueries.readMessageEditDraft(sessionId: String): MessageEditDraft? {
    val draft = selectEditDraft(sessionId).executeAsOneOrNull() ?: return null
    val files = selectEditDraftFiles(sessionId).executeAsList().map { it.toFile() }
    return MessageEditDraft(
        sessionId = sessionId,
        targetMessageId = draft.target_message_id,
        baseRevisionId = draft.base_revision_id,
        revision = draft.revision,
        text = draft.body,
        body = decodeChatMessageBody(draft.message_body),
        attachments = files.map { it.forTurn() },
        selectionStart = draft.selection_start.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        selectionEnd = draft.selection_end.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        createdAt = draft.created_at,
        updatedAt = draft.updated_at,
        attachmentDescriptions = files.associate { it.id to it.description },
    )
}

internal fun ChatDraftQueries.saveMessageEditDraft(
    history: ChatQueries,
    sessionId: String,
    draft: MessageEditDraft?,
    previous: MessageEditDraft?,
) {
    if (draft == previous) return
    val stored = selectEditDraft(sessionId).executeAsOneOrNull()
    // Confirmation can remove the edit in the history transaction before the
    // snapshot writer observes the resulting workspace. There is nothing left
    // to delete in that case; a stale non-null edit still fails the check below.
    if (draft == null && stored == null) return
    check(stored?.revision == previous?.revision) { "Черновик редактирования изменился в другом окне" }
    val oldFiles = selectEditDraftFiles(sessionId).executeAsList()
    if (draft == null) {
        checkNotNull(previous)
        check(deleteEditDraft(sessionId, previous.revision).value == 1L)
    } else {
        check(draft.sessionId == sessionId)
        if (previous == null || draft.targetMessageId != previous.targetMessageId || draft.baseRevisionId != previous.baseRevisionId) {
            val chatId = history.chatForSession(sessionId).executeAsOne()
            check(history.failedUserMessage(chatId, draft.targetMessageId, draft.baseRevisionId).executeAsOneOrNull() != null) {
                "Исходное сообщение недоступно или изменилось"
            }
            val changed = if (previous == null) insertEditDraft(
                sessionId, draft.targetMessageId, draft.baseRevisionId, draft.revision, draft.text,
                encodeChatMessageBody(draft.body), draft.selectionStart.toLong(), draft.selectionEnd.toLong(),
                draft.createdAt, draft.updatedAt,
            ) else replaceEditDraft(
                draft.targetMessageId, draft.baseRevisionId, draft.revision, draft.text, encodeChatMessageBody(draft.body),
                draft.selectionStart.toLong(), draft.selectionEnd.toLong(), draft.createdAt, draft.updatedAt,
                sessionId, previous.revision,
            )
            check(changed.value == 1L)
        } else {
            check(updateEditDraft(
                draft.revision, draft.text, encodeChatMessageBody(draft.body), draft.selectionStart.toLong(),
                draft.selectionEnd.toLong(), draft.updatedAt, sessionId, previous.revision,
            ).value == 1L)
        }
        val files = draft.attachments.map { it.display().copy(description = draft.attachmentDescriptions[it.id]) }
        if (oldFiles.size == files.size && oldFiles.zip(files).withIndex().all { (position, pair) ->
                val (old, file) = pair
                old.file_id == file.id && old.snapshot_id == draft.attachments[position].storageId &&
                    old.transfer_mode == (if (file.deferredReading) "resource_link" else "resource") &&
                    old.original_uri == file.originalUri && old.managed_path == file.managedCopyPath &&
                    old.presentation == file.storedAttachmentHeader()
            }
        ) return
        deleteEditDraftFiles(sessionId)
        files.forEachIndexed { position, file ->
            val snapshot = draft.attachments[position].storageId
            val mode = if (file.deferredReading) "resource_link" else "resource"
            val attachmentId = if (snapshot != null) {
                history.selectSentAttachment(snapshot).executeAsOne().attachment_id
            } else {
                check(file.originalUri != null || file.managedCopyPath != null) { "Вложение черновика недоступно" }
                Uuid.random().toString().also { id ->
                    history.insertAttachment(
                        id, file.name, file.mimeType ?: file.image?.mimeType, file.sourceSizeBytes ?: 0L,
                        file.originalUri, file.managedCopyPath, file.storedAttachmentHeader(),
                    )
                }
            }
            insertEditDraftFile(sessionId, position.toLong(), file.id, attachmentId, mode, snapshot, file.storedAttachmentHeader())
        }
    }
    if (oldFiles.any { it.snapshot_id != null }) history.deleteUnreferencedSentAttachments()
    if (oldFiles.isNotEmpty()) history.deleteUnusedDraftFiles(oldFiles.map { it.attachment_id })
}

private fun SelectEditDraftFiles.toFile(): File =
    Json.decodeFromString<File>(checkNotNull(presentation)).copy(
        id = file_id, catalogSnapshotId = snapshot_id, storedAttachmentId = snapshot_id,
        storedSizeBytes = snapshot_size.takeIf { snapshot_id != null },
        deferredReading = transfer_mode == "resource_link", originalUri = original_uri, managedCopyPath = managed_path,
    )

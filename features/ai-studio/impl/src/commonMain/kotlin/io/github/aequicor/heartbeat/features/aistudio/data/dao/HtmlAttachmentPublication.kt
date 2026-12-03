package io.github.aequicor.heartbeat.features.aistudio.data.dao

import io.github.aequicor.heartbeat.features.aistudio.data.datasource.ManagedAttachmentFiles
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.HtmlDirectoryPrefix
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatTurnMessageRecord
import io.github.aequicor.heartbeat.features.aistudio.data.workspace.attachmentFileSystem
import io.github.aequicor.heartbeat.features.aistudio.db.ChatQueries
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlAttachmentMimeType
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.IOException
import okio.Path.Companion.toPath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal class HtmlAttachmentPublication(dataDirectory: String) {

    private val managed = ManagedAttachmentFiles(dataDirectory.toPath() / "attachments", attachmentFileSystem())
    private val created = mutableListOf<AttachmentLocation.ManagedCopy>()

    fun write(
        history: ChatQueries,
        chatId: String,
        messageId: String,
        file: ChatTurnMessageRecord.Attachment,
    ): String {
        val bytes = if (file.base64Encoded) Base64.decode(file.content) else file.content.encodeToByteArray()
        val hash = bytes.toByteString().sha256().hex()
        val header = Json.parseToJsonElement(file.header).jsonObject
        val eventKey = Buffer().writeUtf8(messageId).writeByte(0).writeUtf8(header.getValue("id").toString())
            .writeByte(0).writeUtf8(hash).readByteString().sha256().hex()
        val replay = history.findHtmlPublication(chatId, eventKey).executeAsOneOrNull()
        return replay ?: publish(history, chatId, eventKey, file, bytes, hash)
    }

    private fun publish(
        history: ChatQueries,
        chatId: String,
        eventKey: String,
        file: ChatTurnMessageRecord.Attachment,
        bytes: ByteArray,
        hash: String,
    ): String {
        val sourceKey = file.originalUri?.takeIf { it.startsWith("file:") || it.startsWith("content:") }
        val existingArtifact = sourceKey?.let { history.findHtmlSource(chatId, it).executeAsOneOrNull() }
        val previous = existingArtifact?.let { history.latestHtmlVersion(it).executeAsOneOrNull() }
        if (previous?.content_hash == hash) {
            history.insertHtmlPublication(chatId, eventKey, previous.id)
            return previous.snapshot_id
        }

        val copy = writeFile(chatId, file.name, bytes)
            ?: return history.writeAttachmentSnapshot(file.copy(content = "", base64Encoded = false), prepared = null)
        val header = Json.parseToJsonElement(file.header).jsonObject
        created += copy
        val artifactId = existingArtifact ?: Uuid.random().toString().also {
            history.insertHtmlArtifact(it, chatId, sourceKey)
        }
        val versionId = Uuid.random().toString()
        val snapshotId = history.writeAttachmentSnapshot(
            file.copy(
                originalUri = null,
                header = sourceKey?.let {
                    JsonObject(header + ("htmlSourceUri" to JsonPrimitive(it))).toString()
                } ?: file.header,
                managedPath = copy.relativePath,
                content = "",
                base64Encoded = false,
                linkUri = "html-preview:$versionId",
            ),
            prepared = null,
        )
        val number = (previous?.number ?: 0L) + 1L
        val baseNumber = previous?.number?.takeIf { previous.content_hash == file.htmlBaseContentHash }
        history.insertHtmlVersion(versionId, artifactId, number, baseNumber, snapshotId, hash)
        history.insertHtmlPublication(chatId, eventKey, versionId)
        val now = Clock.System.now().toEpochMilliseconds()
        for (evicted in history.htmlVersionsToEvict(artifactId, number - RetainedHtmlVersionCount).executeAsList()) {
            val path = evicted.managed_path
            if (path != null) history.queueHtmlCleanup(path)
            history.markHtmlVersionEvicted(now, evicted.snapshot_id)
            history.clearHtmlManagedPath(evicted.attachment_id)
        }
        return snapshotId
    }

    private fun writeFile(chatId: String, name: String, bytes: ByteArray): AttachmentLocation.ManagedCopy? = try {
        val target = AttachmentCopyTarget(
            ProjectId.Ungrouped.value.toString(), chatId, isDraft = false, generatedImage = false,
        )
        managed.store(target, name, HtmlAttachmentMimeType, originalUri = null, namePrefix = HtmlDirectoryPrefix) {
            Buffer().write(bytes)
        }.location as AttachmentLocation.ManagedCopy
    } catch (_: IOException) {
        null
    }

    fun discardUncommitted(failure: Throwable) {
        created.forEach { file ->
            try {
                managed.discard(file)
            } catch (cleanup: IOException) {
                failure.addSuppressed(cleanup)
            }
        }
    }

    fun recover(history: ChatQueries, chatId: String) {
        clean(history)
        try {
            history.transaction {
                history.lockHtmlRecovery()
                val indexed = history.indexedHtmlPaths(chatId).executeAsList().toSet()
                managed.discardUntrackedHtml(chatId, indexed)
            }
        } catch (_: IOException) {
            // Temporary copies are retried the next time this chat is opened.
        }
    }

    fun clean(history: ChatQueries) {
        for (path in history.pendingHtmlCleanup().executeAsList()) {
            try {
                managed.discard(AttachmentLocation.ManagedCopy(path))
                history.completeHtmlCleanup(path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                // The pending record is retried on the next access.
            }
        }
    }
}

private const val RetainedHtmlVersionCount = 15

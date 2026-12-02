package io.github.aequicor.heartbeat.features.aistudio.data.dao

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.toDomain
import io.github.aequicor.heartbeat.features.aistudio.data.exception.DaoException
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatEntryRecord
import io.github.aequicor.heartbeat.features.aistudio.db.ChatQueries
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class MarkdownViewerDaoImpl(
    private val connection: DatabaseConnection,
    @Named("io") private val ioDispatcher: CoroutineDispatcher,
    @Named("studio-chat-writes") private val writeLock: Mutex,
) : MarkdownViewerDao {

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun sessionFiles(sessionId: String): List<ChatEntryRecord.Attachment> = withContext(ioDispatcher) {
        accessStudioDatabase("Read Markdown session files") {
            val queries = ChatQueries(connection.driver)
            val chatId = queries.chatForSession(sessionId).executeAsOneOrNull() ?: return@accessStudioDatabase emptyList()
            queries.markdownMembers(chatId)
        }
    }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun projectId(sessionId: String): String? = withContext(ioDispatcher) {
        accessStudioDatabase("Read Markdown project") {
            val queries = ChatQueries(connection.driver)
            val chatId = queries.chatForSession(sessionId).executeAsOneOrNull() ?: return@accessStudioDatabase null
            queries.catalogProjectForChat(chatId).executeAsOneOrNull()
        }
    }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun copy(sessionId: String, id: String): ChatEntryRecord.Attachment? =
        sessionFiles(sessionId).firstOrNull { it.id == id && it.uri == markdownCopyUri(id) }

    @Throwable(DaoException::class, CancellationException::class)
    override suspend fun registerCopy(sessionId: String, file: AttachmentFile): Boolean = withContext(ioDispatcher) {
        writeLock.withLock {
            accessStudioDatabase("Register Markdown copy") {
                val queries = ChatQueries(connection.driver)
                queries.transactionWithResult {
                    val chatId = queries.chatForSession(sessionId).executeAsOne()
                    val existing = queries.markdownMembers(chatId)
                    if (existing.any { it.uri == markdownCopyUri(file.id) }) return@transactionWithResult true
                    if (existing.any { it.toDomain().name.equals(file.name, ignoreCase = true) }) {
                        return@transactionWithResult false
                    }
                    val location = file.location as AttachmentLocation.ManagedCopy
                    val size = checkNotNull(file.sizeBytes)
                    val header = buildJsonObject {
                        put("id", file.id)
                        put("name", file.name)
                        put("kind", "Markdown")
                        put("mimeType", file.mimeType)
                        put("sourceSizeBytes", size)
                        put("editedAt", queries.editedImageCopyDate().executeAsOne())
                    }
                    queries.insertAttachment(file.id, file.name, file.mimeType, size, null, location.relativePath, header.toString())
                    queries.insertSentAttachment(
                        file.id, file.id, "resource_link", markdownCopyUri(file.id), file.name,
                        null, file.mimeType, size, null, null,
                    )
                    queries.registerEditedImageCopy(chatId, file.id)
                    true
                }
            }
        }
    }
}

private fun ChatQueries.markdownMembers(chatId: String): List<ChatEntryRecord.Attachment> =
    editedImageCopyHeaders(chatId, true) { id, size, header, mime, mode, uri, original, managed ->
        ChatEntryRecord.Attachment(id, size, header, null, mime, mode, uri, originalUri = original, managedPath = managed)
    }.executeAsList() +
        chatFileHeaders(chatId) { id, size, header, mime, mode, uri, original, managed, addedAt ->
            ChatEntryRecord.Attachment(
                id, size, header, null, mime, mode, uri, originalUri = original, managedPath = managed,
                addedAt = addedAt.takeIf(String::isNotEmpty),
            )
        }.executeAsList()

private fun markdownCopyUri(id: String) = "markdown-copy:$id"

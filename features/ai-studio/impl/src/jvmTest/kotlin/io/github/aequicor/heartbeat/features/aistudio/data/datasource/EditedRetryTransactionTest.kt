package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatDraftOwnership
import io.github.aequicor.heartbeat.features.aistudio.data.dao.recoverInterruptedDrafts
import io.github.aequicor.heartbeat.features.aistudio.data.dao.UntrackedChatDraftOwnership
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatInterruptionLabels
import io.github.aequicor.heartbeat.features.aistudio.data.workspace.readMessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.data.workspace.saveMessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatHistoryDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentTransferMode
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentAttachmentMetadata
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentMessageAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.PrepareChatContextUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.RestartEngineSessionUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SendChatMessageUseCaseImpl
import java.lang.reflect.Proxy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

class EditedRetryTransactionTest {

    @Test
    fun commitsAttachmentBeforeAgentSetupAndKeepsItAfterRejectedSend() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val uri = "file:///file.txt"
            db.chatQueries.insertAttachment("draft-file", "file.txt", "text/plain", 4, uri, null, "{}")
            db.chatDraftQueries.insertDraft("session", "input-1", "first prompt")
            db.chatDraftQueries.insertDraftFile("session", 0, "file", "draft-file", "resource")
            val source = AttachmentFile("file", "file.txt", AttachmentLocation.Original(uri), null, "text/plain", 4)
            val file = ChatAttachment("file", "file.txt", "Text", "", null, null, 4, source = source, mimeType = "text/plain")
            val files = testProxy<ChatAttachmentDataSource> { method, _ ->
                when (method) {
                    "reference" -> uri
                    "read" -> uri to "data".encodeToByteArray()
                    else -> error("Unexpected attachment call: $method")
                }
            }
            val updates = mutableListOf<ChatHistoryEntry.Delivery>()
            val useCase = SendChatMessageUseCaseImpl(
                ChatConversationDataSourceImpl(dao),
                PrepareChatContextUseCase {
                    assertEquals(listOf(ChatHistoryEntry.Delivery.Sending), updates)
                    val queued = db.chatQueries.selectMessage(chatId, "message").executeAsOne()
                    assertEquals("draft", queued.status)
                    assertEquals("", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
                    Result.failure(io.github.aequicor.heartbeat.features.aistudio.domain.exception.AttachmentTransferException("Unsupported"))
                },
                RestartEngineSessionUseCase { _, _ ->
                    Result.failure(io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException("Restart not expected"))
                },
                files,
                testProxy<ChatHistoryDataSource> { method, _ -> error("Unexpected history call: $method") },
            )
            val result = useCase("session", "message", "first prompt", listOf(file), "input-1", null, started = { true }) {
                updates += it.user.delivery
            }
            assertNotNull(result.exceptionOrNull())
            assertEquals(listOf(ChatHistoryEntry.Delivery.Sending, ChatHistoryEntry.Delivery.Failed), updates)
            val failed = db.chatQueries.selectMessage(chatId, "message").executeAsOne()
            val retry = assertNotNull(dao.reserveRetry("session", "message", failed.revision_id))
            assertNull(dao.reserveRetry("session", "message", failed.revision_id))
            val restored = retry.toDomain().message as ChatHistoryEntry.User
            val snapshot = restored.sentAttachments.single() as SentMessageAttachment.Resource
            assertEquals(SentMessageAttachment.Resource.Content.Text("data"), snapshot.content)
        }
    }

    @Test
    fun interruptedPromptBeforeDispatchCanBeRetried() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val ownerId = Uuid.random()
            val ownership = object : ChatDraftOwnership {
                override fun claim(): Uuid = ownerId
                override fun ended(owner: Uuid): Boolean = owner == ownerId
            }
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), ownership,
            )
            val sending = ChatHistoryEntry.User(
                "message", "12:00", "text", null, emptyList(), ChatHistoryEntry.Delivery.Sending, null, false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly,
            )
            dao.save("session", listOf(sending.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            db.chatQueries.recoverInterruptedDrafts(chatId, ownership, ChatInterruptionLabels("unknown", "stopped", "stopped"))
            val recovered = db.chatQueries.selectMessage(chatId, "message").executeAsOne()
            val header = kotlinx.serialization.json.Json.parseToJsonElement(recovered.presentation).jsonObject
            assertEquals("error", recovered.status)
            assertEquals("true", header.getValue("retryAllowed").jsonPrimitive.content)
            assertEquals("true", header.getValue("resumeQueuedSend").jsonPrimitive.content)
            assertNotNull(dao.reserveRetry("session", "message", recovered.revision_id))
        }
    }

    @Test
    fun failedAttachmentUpdateRollsBackEditAndPreservesBothDrafts() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val failed = ChatHistoryEntry.User(
                "message", "12:00", "original", null, emptyList(), ChatHistoryEntry.Delivery.Failed, "failed", false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly,
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            db.chatDraftQueries.insertDraft("session", "normal", "normal text")
            val source = AttachmentFile("file", "file.txt", AttachmentLocation.Original("file:///file.txt"), null, "text/plain", 4)
            val file = ChatAttachment("file", "file.txt", "Text", "data", null, null, 4, source = source, mimeType = "text/plain")
            val edit = MessageEditDraft("session", "message", base, "edit-1", "first edit", null, listOf(file), 1, 4, 1, 1)
            db.chatDraftQueries.transaction { db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", edit, null) }
            val invalid = ChatAttachment("missing", "missing.txt", "Text", "", null, null, null)
            val changed = edit.copy(revision = "edit-2", text = "second edit", attachments = listOf(file, invalid))

            assertFailsWith<Exception> {
                db.chatDraftQueries.transaction {
                    db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", changed, edit)
                }
            }

            val restored = assertNotNull(db.chatDraftQueries.readMessageEditDraft("session"))
            assertEquals("edit-1", restored.revision)
            assertEquals("first edit", restored.text)
            assertEquals(listOf("file"), restored.attachments.map { it.id })
            assertEquals(1, restored.selectionStart)
            assertEquals(4, restored.selectionEnd)
            assertEquals("normal text", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
            assertEquals(base, db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id)
        }
    }

    @Test
    fun switchingTargetsIsAtomicAndPreservesNormalDraft() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val first = ChatHistoryEntry.User(
                "first", "12:00", "first text", null, emptyList(), ChatHistoryEntry.Delivery.Failed, "failed", false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly,
            )
            dao.save("session", listOf(first.toTurnRecord(), first.copy(id = "second", text = "second text").toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val firstRevision = db.chatQueries.selectMessage(chatId, "first").executeAsOne().revision_id
            val secondRevision = db.chatQueries.selectMessage(chatId, "second").executeAsOne().revision_id
            db.chatDraftQueries.insertDraft("session", "normal", "normal text")
            val edit = MessageEditDraft("session", "first", firstRevision, "edit-1", "first text", null, emptyList(), 0, 0, 1, 1)
            db.chatDraftQueries.transaction { db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", edit, null) }
            val replacement = edit.copy(targetMessageId = "second", baseRevisionId = secondRevision, revision = "edit-2", text = "second text")
            assertFailsWith<Exception> {
                db.chatDraftQueries.transaction {
                    db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", replacement.copy(baseRevisionId = firstRevision), edit)
                }
            }
            assertEquals("first", db.chatDraftQueries.selectEditDraft("session").executeAsOne().target_message_id)
            db.chatDraftQueries.transaction { db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", replacement, edit) }
            assertEquals("second", db.chatDraftQueries.selectEditDraft("session").executeAsOne().target_message_id)
            assertEquals("normal text", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
        }
    }

    @Test
    fun attachmentBindingChangesSurviveRestoreAndDoNotChangeOriginal() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val source = AttachmentFile("file", "old.txt", AttachmentLocation.Original("file:///old.txt"), "old description", "text/plain", 4)
            val file = ChatAttachment("file", "old.txt", "Text", "data", null, null, 4, source = source, mimeType = "text/plain")
            val oldSnapshot = SentMessageAttachment.Resource(
                SentAttachmentMetadata("file", "old.txt", "old description", "text/plain", 4),
                "file:///old.txt", SentMessageAttachment.Resource.Content.Text("data"),
            )
            val failed = ChatHistoryEntry.User(
                "message", "12:00", "old", null, listOf(file), ChatHistoryEntry.Delivery.Failed, "failed", false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly, sentAttachments = listOf(oldSnapshot),
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            val originalSnapshotId = db.chatQueries.selectParts(base).executeAsList().first { it.kind == "attachment" }.sent_attachment_id!!
            val changedFile = file.copy(name = "new.txt", storageId = originalSnapshotId, source = source.copy(name = "new.txt", description = "new description"))
            val edit = MessageEditDraft(
                "session", "message", base, "edit", "new", null, listOf(changedFile), 3, 3, 1, 1,
                mapOf("file" to "new description"),
            )
            db.chatDraftQueries.transaction { db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", edit, null) }
            val restored = assertNotNull(db.chatDraftQueries.readMessageEditDraft("session"))
            assertEquals("new.txt", restored.attachments.single().name)
            assertEquals("new description", restored.attachmentDescriptions["file"])
            val staleBinding = failed.copy(
                text = "new", delivery = ChatHistoryEntry.Delivery.Sending, files = listOf(changedFile),
                sentAttachments = listOf(oldSnapshot),
            )
            assertFailsWith<Exception> { dao.commitEditedRetry("session", staleBinding.toTurnRecord(), "edit") }
            assertNotNull(db.chatDraftQueries.selectEditDraft("session").executeAsOneOrNull())
            val changedSnapshot = oldSnapshot.copy(metadata = oldSnapshot.metadata.copy(name = "new.txt", description = "new description"))
            val edited = failed.copy(
                text = "new", delivery = ChatHistoryEntry.Delivery.Sending, files = listOf(changedFile),
                sentAttachments = listOf(changedSnapshot),
            )
            val committed = assertNotNull(dao.commitEditedRetry("session", edited.toTurnRecord(), "edit"))
            val newSnapshotId = db.chatQueries.selectParts(committed.revision).executeAsList().first { it.kind == "attachment" }.sent_attachment_id!!
            assertNotEquals(originalSnapshotId, newSnapshotId)
            assertEquals("old.txt", db.chatQueries.selectSentAttachment(originalSnapshotId).executeAsOne().name)
            assertEquals("old description", db.chatQueries.selectSentAttachment(originalSnapshotId).executeAsOne().description)
            assertEquals("new.txt", db.chatQueries.selectSentAttachment(newSnapshotId).executeAsOne().name)
            assertEquals("new description", db.chatQueries.selectSentAttachment(newSnapshotId).executeAsOne().description)
            assertEquals("new.txt", db.chatQueries.snapshotHeader(newSnapshotId).executeAsOne().presentation?.let {
                kotlinx.serialization.json.Json.parseToJsonElement(it).jsonObject["name"]?.jsonPrimitive?.content
            })
        }
    }

    @Test
    fun editedTransferModeSurvivesRestoreAndCreatesANewSnapshot() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val source = AttachmentFile("file", "file.txt", AttachmentLocation.Original("file:///file.txt"), null, "text/plain", 4)
            val file = ChatAttachment("file", "file.txt", "Text", "data", null, null, 4, source = source, mimeType = "text/plain")
            val metadata = SentAttachmentMetadata("file", "file.txt", null, "text/plain", 4)
            val original = SentMessageAttachment.Resource(metadata, "file:///file.txt", SentMessageAttachment.Resource.Content.Text("data"))
            val failed = ChatHistoryEntry.User(
                "message", "12:00", "old", null, listOf(file), ChatHistoryEntry.Delivery.Failed, "failed", false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly, sentAttachments = listOf(original),
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            val originalId = db.chatQueries.selectParts(base).executeAsList().first { it.kind == "attachment" }.sent_attachment_id!!
            val linked = file.copy(storageId = originalId, transferMode = AttachmentTransferMode.ResourceLink)
            val edit = MessageEditDraft("session", "message", base, "edit", "new", null, listOf(linked), 3, 3, 1, 1)
            db.chatDraftQueries.transaction { db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", edit, null) }
            assertEquals(AttachmentTransferMode.ResourceLink, db.chatDraftQueries.readMessageEditDraft("session")?.attachments?.single()?.transferMode)
            val edited = failed.copy(
                text = "new", delivery = ChatHistoryEntry.Delivery.Sending, files = listOf(linked),
                sentAttachments = listOf(SentMessageAttachment.ResourceLink(metadata, "file:///file.txt")),
            )
            val committed = assertNotNull(dao.commitEditedRetry("session", edited.toTurnRecord(), "edit"))
            val newId = db.chatQueries.selectParts(committed.revision).executeAsList().first { it.kind == "attachment" }.sent_attachment_id!!
            assertNotEquals(originalId, newId)
            assertEquals("resource", db.chatQueries.selectSentAttachment(originalId).executeAsOne().transfer_mode)
            assertEquals("resource_link", db.chatQueries.selectSentAttachment(newId).executeAsOne().transfer_mode)
        }
    }

    @Test
    fun editedAttachmentIsPreparedCommittedAndSentToEngine() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val source = AttachmentFile("file", "old.txt", AttachmentLocation.Original("file:///file.txt"), "old", "text/plain", 4)
            val file = ChatAttachment("file", "old.txt", "Text", "data", null, null, 4, source = source, mimeType = "text/plain")
            val metadata = SentAttachmentMetadata("file", "old.txt", "old", "text/plain", 4)
            val original = SentMessageAttachment.Resource(metadata, "file:///file.txt", SentMessageAttachment.Resource.Content.Text("data"))
            val failed = ChatHistoryEntry.User(
                "message", "12:00", "old text", null, listOf(file), ChatHistoryEntry.Delivery.Failed, "failed", false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly, sentAttachments = listOf(original),
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            val originalId = db.chatQueries.selectParts(base).executeAsList().first { it.kind == "attachment" }.sent_attachment_id!!
            db.chatDraftQueries.insertDraft("session", "normal", "keep normal")
            val editedFile = file.copy(name = "new.txt", storageId = originalId, transferMode = AttachmentTransferMode.ResourceLink)
            val edit = MessageEditDraft(
                "session", "message", base, "edit", "edited text", null, listOf(editedFile), 11, 11, 1, 1,
                mapOf("file" to "new description"),
            )
            db.chatDraftQueries.transaction { db.chatDraftQueries.saveMessageEditDraft(db.chatQueries, "session", edit, null) }
            var sentText: String? = null
            var sentAttachments: List<SentMessageAttachment>? = null
            var unavailable = true
            val engine = testProxy<ChatEngineConversationDataSource> { method, arguments ->
                when (method) {
                    "resolveAttachmentUri" -> "file:///file.txt"
                    "send" -> {
                        sentText = arguments[0] as String
                        @Suppress("UNCHECKED_CAST")
                        val attachments = arguments[1] as List<SentMessageAttachment>
                        sentAttachments = attachments
                        Unit
                    }
                    else -> error("Unexpected engine call: $method")
                }
            }
            val history = testProxy<ChatHistoryDataSource> { method, _ ->
                if (method == "catalogAttachment") original else error("Unexpected history call: $method")
            }
            val files = testProxy<ChatAttachmentDataSource> { method, _ ->
                when (method) {
                    "reference" -> "file:///file.txt"
                    "inspect" -> if (unavailable) error("File unavailable") else source
                    else -> error("Unexpected attachment call: $method")
                }
            }
            val useCase = SendChatMessageUseCaseImpl(
                ChatConversationDataSourceImpl(dao), PrepareChatContextUseCase { Result.success(engine) },
                RestartEngineSessionUseCase { _, _ ->
                    Result.failure(io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException("Restart not expected"))
                },
                files, history,
            )
            assertNotNull(useCase.retryEdited(edit, started = { true }, update = {}).exceptionOrNull())
            assertNull(sentText)
            assertEquals(base, db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id)
            assertEquals("edit", db.chatDraftQueries.selectEditDraft("session").executeAsOne().revision)
            assertEquals("keep normal", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
            unavailable = false
            useCase.retryEdited(edit, started = { true }, update = {}).getOrThrow()
            assertEquals("edited text", sentText)
            val sent = assertNotNull(sentAttachments).single() as SentMessageAttachment.ResourceLink
            assertEquals("new.txt", sent.metadata.name)
            assertEquals("new description", sent.metadata.description)
            assertEquals("file:///file.txt", sent.uri)
            assertNull(db.chatDraftQueries.selectEditDraft("session").executeAsOneOrNull())
            assertEquals("keep normal", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
            assertNotEquals(base, db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id)
        }
    }

    private inline fun <reified T> testProxy(crossinline call: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args ?: emptyArray())
        } as T

    @Test
    fun confirmationReplacesFailedRevisionOnceWithoutConsumingNormalDraft() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val failed = ChatHistoryEntry.User(
                id = "message", time = "12:00", text = "old", promptId = null, files = emptyList(),
                delivery = ChatHistoryEntry.Delivery.Failed, error = "failed", answers = false,
                scenario = ChatHistoryEntry.Scenario.Standard, access = ChatHistoryEntry.Access.ReadOnly,
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            db.chatDraftQueries.insertDraft("session", "normal", "keep me")
            db.chatDraftQueries.insertEditDraft("session", "message", base, "edit", "new", null, 3, 3, 1, 1)
            val sending = failed.copy(text = "new", delivery = ChatHistoryEntry.Delivery.Sending)

            val committed = assertNotNull(dao.commitEditedRetry("session", sending.toTurnRecord(), "edit"))
            assertNotEquals(base, committed.revision)
            assertNull(dao.commitEditedRetry("session", sending.toTurnRecord(), "edit"))
            assertNull(db.chatDraftQueries.selectEditDraft("session").executeAsOneOrNull())
            assertEquals("keep me", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
            assertEquals("new", db.chatQueries.selectParts(committed.revision).executeAsOne().body)
        }
    }

    @Test
    fun interruptedEditedRetryRecoversAsUnknownWithoutDuplicatingHistory() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val ownerId = Uuid.random()
            val ownership = object : ChatDraftOwnership {
                override fun claim(): Uuid = ownerId
                override fun ended(owner: Uuid): Boolean = owner == ownerId
            }
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), ownership,
            )
            val failed = ChatHistoryEntry.User(
                "message", "12:00", "old", null, emptyList(), ChatHistoryEntry.Delivery.Failed, "failed", false,
                ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.ReadOnly,
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            db.chatDraftQueries.insertDraft("session", "normal", "keep normal")
            db.chatDraftQueries.insertEditDraft("session", "message", base, "edit", "edited", null, 0, 0, 1, 1)
            val sending = failed.copy(text = "edited", delivery = ChatHistoryEntry.Delivery.Sending)
            val committed = assertNotNull(dao.commitEditedRetry("session", sending.toTurnRecord(), "edit"))
            val beforeDispatch = kotlinx.serialization.json.Json.parseToJsonElement(committed.header).jsonObject
            assertEquals("false", beforeDispatch.getValue("dispatchStarted").jsonPrimitive.content)
            val committedUser = committed.toDomain().message as ChatHistoryEntry.User
            dao.save("session", listOf(committedUser.copy(dispatchStarted = true).toTurnRecord()))
            val afterDispatch = kotlinx.serialization.json.Json.parseToJsonElement(
                db.chatQueries.selectMessage(chatId, "message").executeAsOne().presentation,
            ).jsonObject
            assertEquals("true", afterDispatch.getValue("dispatchStarted").jsonPrimitive.content)
            db.chatQueries.recoverInterruptedDrafts(chatId, ownership, ChatInterruptionLabels("unknown", "stopped", "stopped"))
            val recovered = db.chatQueries.selectMessage(chatId, "message").executeAsOne()
            val header = kotlinx.serialization.json.Json.parseToJsonElement(recovered.presentation).jsonObject
            assertEquals(committed.revision, recovered.revision_id)
            assertEquals("error", recovered.status)
            assertEquals("Failed", header.getValue("delivery").jsonPrimitive.content)
            assertEquals("false", header.getValue("retryAllowed").jsonPrimitive.content)
            assertEquals("unknown", header.getValue("error").jsonPrimitive.content)
            assertEquals("false", header.getValue("resumeQueuedSend").jsonPrimitive.content)
            assertNull(dao.reserveRetry("session", "message", recovered.revision_id))
            assertNull(db.chatDraftQueries.selectEditDraft("session").executeAsOneOrNull())
            assertEquals("keep normal", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
            assertNull(dao.commitEditedRetry("session", sending.toTurnRecord(), "edit"))
        }
    }

    @Test
    fun rejectedConfirmationKeepsBothDraftsAndOriginalRevision() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            val db = HeartbeatDatabase(driver)
            db.studioSessionQueries.insertSession("session", "00000000-0000-0000-0000-000000000000", "Chat", 0, 0, null)
            val dao = ChatConversationDaoImpl(
                object : DatabaseConnection { override val driver = driver },
                StandardTestDispatcher(testScheduler), Mutex(), UntrackedChatDraftOwnership,
            )
            val failed = ChatHistoryEntry.User(
                id = "message", time = "12:00", text = "old", promptId = null, files = emptyList(),
                delivery = ChatHistoryEntry.Delivery.Failed, error = "failed", answers = false,
                scenario = ChatHistoryEntry.Scenario.Standard, access = ChatHistoryEntry.Access.ReadOnly,
            )
            dao.save("session", listOf(failed.toTurnRecord()))
            val chatId = db.chatQueries.chatForSession("session").executeAsOne()
            val base = db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id
            db.chatDraftQueries.insertDraft("session", "normal", "normal")
            db.chatDraftQueries.insertEditDraft("session", "message", base, "edit", "new", null, 0, 0, 1, 1)
            val mismatch = failed.copy(text = "different", delivery = ChatHistoryEntry.Delivery.Sending)

            assertFailsWith<Exception> { dao.commitEditedRetry("session", mismatch.toTurnRecord(), "edit") }
            assertEquals(base, db.chatQueries.selectMessage(chatId, "message").executeAsOne().revision_id)
            assertEquals("new", db.chatDraftQueries.selectEditDraft("session").executeAsOne().body)
            assertEquals("normal", db.chatDraftQueries.selectDraft("session").executeAsOne().body)
            assertNull(dao.commitEditedRetry("session", mismatch.toTurnRecord(), "stale"))
        }
    }
}

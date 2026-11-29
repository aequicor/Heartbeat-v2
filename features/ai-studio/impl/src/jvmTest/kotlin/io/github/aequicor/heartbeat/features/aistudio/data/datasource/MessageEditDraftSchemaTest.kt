package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.aequicor.heartbeat.features.aistudio.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatSourceReference
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatSourceSnapshot
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.displayReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.selectionLength
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MessageEditDraftSchemaTest {

    @Test
    fun selectionCountsEachQuoteAsOneEditorPosition() {
        val quote = ChatSourceSnapshot(
            ChatSourceReference(1, 2, ChatSourceReference.Kind.Message), ChatSourceSnapshot.Role.User, null,
            listOf(ChatSourceSnapshot.Fragment("a long quote", ChatSourceSnapshot.Fragment.Format.Plain)),
        )
        val body = ChatMessageBody(content = listOf(
            ChatMessageBody.Node.Text("a"), ChatMessageBody.Node.Quote(quote), ChatMessageBody.Node.Text("b"),
        ))
        val draft = Draft(text = body.text, references = body.displayReferences(), selectionStart = 1, selectionEnd = 3)
        assertEquals("ab", draft.text)
        assertEquals(3, draft.selectionLength())
    }

    @Test
    fun editDraftIsIndependentAndStaleWritesCannotRestoreIt() {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), HeartbeatDatabase.Schema).use { driver ->
            driver.execute(null, "PRAGMA foreign_keys = ON", 0)
            val database = HeartbeatDatabase(driver)
            database.studioProjectQueries.insertProject("project", "Project", "/project", 1, 0)
            database.studioSessionQueries.insertSession("session", "project", "Chat", 1, 0, null)
            val drafts = database.chatDraftQueries
            drafts.insertDraft("session", "normal-revision", "normal text")

            assertEquals(1L, drafts.insertEditDraft("session", "message", 42, "edit-1", "original", null, 8, 8, 1, 1).value)
            assertEquals(0L, drafts.insertEditDraft("session", "other", 43, "other", "text", null, 0, 0, 1, 1).value)
            assertEquals(1L, drafts.updateEditDraft("edit-2", "changed", null, 3, 4, 2, "session", "edit-1").value)
            assertEquals(0L, drafts.updateEditDraft("stale", "old", null, 0, 0, 3, "session", "edit-1").value)
            assertEquals("changed", drafts.selectEditDraft("session").executeAsOne().body)
            assertEquals(3L, drafts.selectEditDraft("session").executeAsOne().selection_start)
            assertEquals(4L, drafts.selectEditDraft("session").executeAsOne().selection_end)
            assertEquals(0L, drafts.deleteEditDraft("session", "edit-1").value)
            assertEquals(1L, drafts.deleteEditDraft("session", "edit-2").value)
            assertEquals(0L, drafts.updateEditDraft("stale", "old", null, 0, 0, 3, "session", "edit-2").value)
            assertNull(drafts.selectEditDraft("session").executeAsOneOrNull())
            assertEquals("normal text", drafts.selectDraft("session").executeAsOne().body)
            drafts.updateDraft("normal-2", "normal text", null, 2, 5, "session")
            assertEquals(2L, drafts.selectDraft("session").executeAsOne().selection_start)
            assertEquals(5L, drafts.selectDraft("session").executeAsOne().selection_end)
        }
    }

    @Test
    fun editAttachmentKeepsItsResourceUntilTheDraftIsDeleted() {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), HeartbeatDatabase.Schema).use { driver ->
            driver.execute(null, "PRAGMA foreign_keys = ON", 0)
            val database = HeartbeatDatabase(driver)
            database.studioProjectQueries.insertProject("project", "Project", "/project", 1, 0)
            database.studioSessionQueries.insertSession("session", "project", "Chat", 1, 0, null)
            val drafts = database.chatDraftQueries
            drafts.insertEditDraft("session", "message", 42, "edit", "text", null, 0, 0, 1, 1)
            driver.execute(null, "INSERT INTO attachment(id, name, size_bytes) VALUES ('file', 'file.txt', 0)", 0)
            drafts.insertEditDraftFile("session", 0, "file", "file", "resource", null, "{}")

            database.chatQueries.deleteUnreferencedAttachments()
            assertEquals(1, drafts.selectEditDraftFiles("session").executeAsList().size)
            drafts.deleteEditDraft("session", "edit")
            database.chatQueries.deleteUnreferencedAttachments()
            val count = driver.executeQuery(null, "SELECT count(*) FROM attachment WHERE id = 'file'", { cursor ->
                cursor.next()
                app.cash.sqldelight.db.QueryResult.Value(cursor.getLong(0))
            }, 0).value
            assertEquals(0L, count)
        }
    }
}

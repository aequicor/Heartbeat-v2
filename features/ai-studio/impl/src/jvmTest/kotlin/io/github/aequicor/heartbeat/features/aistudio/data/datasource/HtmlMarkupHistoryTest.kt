package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatHistoryDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.UntrackedChatDraftOwnership
import io.github.aequicor.heartbeat.features.aistudio.db.ChatQueries
import io.github.aequicor.heartbeat.features.aistudio.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.aistudio.db.StudioSessionQueries
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlPromptMarkup
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentAttachmentMetadata
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SentMessageAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.withHtmlMarkupYaml
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal class HtmlMarkupHistoryTest {

    @Test
    fun catalogBindingsSurviveTheHistoryRoundTrip() = runTest {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            HeartbeatDatabase.Schema.create(driver)
            StudioSessionQueries(driver).insertSession(
                id = "session", project_id = "00000000-0000-0000-0000-000000000000",
                title = "HTML markup", sent_seconds = 0, sent_nanos = 0, parent_id = null,
            )
            val sql = ChatQueries(driver)
            val html = "<button id='target'>Go</button>"
            val size = html.encodeToByteArray().size.toLong()
            sql.insertAttachment("stored-file", "scene.html", "text/html", size, null, null,
                """{"id":"catalog-file","name":"scene.html","kind":"HTML","content":""}""")
            sql.insertSentAttachment("version-snapshot", "stored-file", "resource", "file:///scene.html",
                "scene.html", null, "text/html", size, html, null)
            val connection = object : DatabaseConnection { override val driver = driver }
            val io = StandardTestDispatcher(testScheduler)
            val lock = Mutex()
            val conversation = ChatConversationDaoImpl(connection, io, lock, UntrackedChatDraftOwnership)
            val history = ChatHistoryDaoImpl(connection, io, lock, UntrackedChatDraftOwnership)
            val file = ChatAttachment(
                "version-snapshot", "scene.html", "HTML", html, null, "version-snapshot", size,
                mimeType = "text/html",
            )
            val body = ChatMessageBody(htmlMarkup = listOf(HtmlPromptMarkup(
                file.id, 4, null, listOf(HtmlPromptMarkup.Marker(1, "#target", "Shift the label")),
            )))
            val snapshot = SentMessageAttachment.Resource(
                SentAttachmentMetadata(file.id, file.name, null, "text/html", size),
                "file:///scene.html", SentMessageAttachment.Resource.Content.Text(html),
            )
            val user = ChatHistoryEntry.User(
                "prompt", "12:00", "", null, listOf(file), ChatHistoryEntry.Delivery.Sent, null,
                answers = false, ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.Workspace,
                sentAttachments = listOf(snapshot), messageBody = body,
            )
            conversation.save("session", listOf(user.toTurnRecord()))
            val restored = assertIs<ChatHistoryEntry.User>(history.source("session", user.id, null)?.toDomain()?.message)
            assertEquals(file.id, restored.files.single().id)
            val yaml = restored.text.withHtmlMarkupYaml(
                restored.messageBody?.htmlMarkup.orEmpty(), restored.sentAttachments.map { it.metadata },
            )
            assertContains(yaml, "\"file_id\":\"version-snapshot\"")
            assertContains(yaml, "\"selector\":\"#target\"")
        }
    }
}

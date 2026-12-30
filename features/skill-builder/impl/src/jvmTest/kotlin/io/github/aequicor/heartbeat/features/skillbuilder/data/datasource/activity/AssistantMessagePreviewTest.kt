package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.AgentMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.UserMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AssistantMessagePreviewTest {

    private fun String.preview(): String = activityMessage(AssistantPhase, reasoning = false)

    @Test
    fun streamsOneMessageWhileKeepingNestedFieldsAndTheActionPrivate() {
        val header = """{"kind":"Proposal","changes":{"nested":[{"message":"private"}]},"message":"Пр"""
        assertEquals("Пр", header.preview())
        assertEquals("Привет", (header + "ивет").preview())
        assertEquals("Привет", (header + """ивет","run":"Start","applyResult":"private"}""").preview())
        val beginning = """{"kind":"Read","message":"Сверю [данные] и {итог}","target":"private"}"""
        assertEquals("Сверю [данные] и {итог}", beginning.preview())
    }

    @Test
    fun splitEscapesAndSurrogatePairsNeverExposeRawJson() {
        val start = "{\"message\":\"Готово"
        assertEquals("Готово", (start + "\\").preview())
        assertEquals("Готово", (start + "\\u00").preview())
        assertEquals("Готово", (start + "\\ud83d").preview())
        assertEquals("Готово", (start + "\\ud83d\\ude").preview())
        assertEquals("Готово🙂", (start + "\\ud83d\\ude42").preview())
        assertEquals("Готово\n\"Да\"\\путь", (start + "\\n\\\"Да\\\"\\\\путь").preview())
        assertEquals("", (start + "\\x").preview())
    }

    @Test
    fun ignoresNestedKeysProseNonStringsAndOtherTurns() {
        listOf(
            """{"changes":{"message":"private"}""",
            """{"args":[{"message":"private"}]}""",
            """[{"message":"private"}]""",
            """{"message":{"message":"private"}}""",
            """{"reason":"\"message\":\"private\""}""",
            """{"message":null}""",
            """{"message":true}""",
            """{"notMessage":"private"}{"message":"private"}""",
            """prefix {"message":"private"}""",
            """{"kind":"Proposal","message":""",
        ).forEach { assertEquals("", it.preview(), it) }
    }

    @Test
    fun showsTheThoughtAsIsAndSanitizesDecodedContentBeforeEmittingAnything() {
        val answer = """{"kind":"Answer","message":"Привет"}"""
        // A thought is never parsed as a reply: the line is shown as written.
        assertEquals(answer, answer.activityMessage(AssistantPhase, reasoning = true))
        assertEquals("", answer.activityMessage(DraftPhase, reasoning = false))
        assertEquals("[скрыто]", """{"message":"sk-abcdef""".preview())
        assertEquals("[скрыто]", """{"message":"pa\u0073sword=private""".preview())
        assertEquals("[скрыто]", """{"message":"-----BEGIN PRIVATE KEY-----""".preview())
        assertEquals("~/project", """{"message":"/home/person/project""".preview())
    }

    @Test
    fun oneLiveRowUpdatesAcrossMultipleTextChunksNextToTheThought() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("turn", AssistantPhase, "/project", { false }, rows::add)
        val previous = AgentMessage("previous", listOf(SessionContent.Text("""{"message":"previous"}""")))
        val user = UserMessage("user", listOf(SessionContent.Text("Проверь")))
        val thought = AgentMessage("reason", listOf(SessionContent.Text("Проверяю данные")), reasoning = true)
        val reply = AgentMessage("visible", listOf(SessionContent.Text("{\"message\":\"Провер")))
        val items = listOf(previous, user, thought)
        val window = MessageWindow(items + reply, MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val turn = SessionTurn("turn", SessionTurn.Status.Running)
        val state = SessionState(SessionStatus.Running, window, turn = turn)
        fun emitted(kind: String) = rows.filter { it.kind == kind }
        mapper.observe(state, listOf())
        assertEquals("Проверяю данные", emitted("reasoning").single().title)
        // Only the last item is streaming: the thought is closed once the reply starts.
        assertEquals("done", emitted("reasoning").single().status)
        assertEquals("Провер", emitted("message").single().title)
        val next = reply.copy(content = reply.content + SessionContent.Text("ено\",\"run\":\"Start\"}"))
        mapper.finish(
            state.copy(
                messages = window.copy(items = items + next),
                turn = turn.copy(status = SessionTurn.Status.Completed),
            ),
            "done",
        )
        assertEquals(listOf("Провер", "Проверено"), emitted("message").map { it.title })
        assertEquals(listOf("running", "done"), emitted("message").map { it.status })
        assertTrue(emitted("message").all { it.id == emitted("message").first().id })
        assertEquals(1, emitted("reasoning").size)
    }
}

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatMessage
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.UserMessage

/**
 * The wizard persists Markdown. Keep the editor's rich draft and source IDs in
 * this conversation only. Ordinary pasted Markdown never creates a source link.
 */
internal class SkillChatReferences {
    private data class Entry(val markdown: String, val draft: ChatDraft)

    private var editing by mutableStateOf<Entry?>(null)
    private var pending by mutableStateOf<Entry?>(null)
    private var knownUsers = setOf<String>()
    private val sent = mutableMapOf<String, Entry>()

    fun edit(value: ChatDraft): String {
        val markdown = value.markdown
        editing = value.entry(markdown)
        return markdown
    }

    fun send(value: ChatDraft, messages: List<ChatMessage>): String {
        val context = value.replyTo?.let { ChatDraft().quote(it).markdown }
        val markdown = listOfNotNull(context, value.markdown).joinToString("\n\n").trim()
        pending = value.entry(markdown)
        knownUsers = if (pending == null) setOf() else messages.filterIsInstance<UserMessage>()
            .mapTo(mutableSetOf()) { it.id }
        editing = null
        return markdown
    }

    private fun ChatDraft.entry(markdown: String): Entry? =
        if (replyTo == null && quotes.isEmpty()) null else Entry(markdown, copy(files = listOf()))

    fun draft(source: ChatDraft): ChatDraft {
        val editor = editing?.takeIf { it.markdown == source.text }?.draft
        return editor?.copy(files = source.files) ?: source
    }

    // Bind only to a new user message acknowledged by the store. A matching
    // earlier prompt, a branch toggle or a streamed reply is not an ack.
    fun acknowledgedId(rows: List<ChatMessage>): String? {
        val next = pending ?: return null
        return rows.lastOrNull {
            it is UserMessage && it.id !in knownUsers && it.text.trim() == next.markdown
        }?.id
    }

    fun accept(id: String) {
        sent[id] = pending ?: return
        knownUsers = setOf()
        pending = null
    }

    fun restore(rows: List<ChatMessage>, ack: String?): List<ChatMessage> {
        if (sent.isEmpty() && ack == null) return rows
        return rows.map { row ->
            val entry = if (row.id == ack) pending else sent[row.id]
            if (entry != null && row is UserMessage && row.text.trim() == entry.markdown) {
                row.copy(content = entry.draft.copy(files = row.files))
            } else row
        }
    }
}

@Composable
internal fun SkillChatReferences.project(snapshot: ChatSnapshot): ChatSnapshot {
    val rows = snapshot.messages
    val ack = acknowledgedId(rows)
    if (ack != null) SideEffect { accept(ack) }
    val history = remember(this, rows, ack) { restore(rows, ack) }
    return snapshot.copy(messages = history, draft = draft(snapshot.draft))
}

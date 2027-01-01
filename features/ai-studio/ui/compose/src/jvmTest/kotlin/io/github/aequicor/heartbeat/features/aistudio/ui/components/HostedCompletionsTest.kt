package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.CompletionAction

class HostedCompletionsTest {
    @Test
    fun catalogEntryRemovesTheQueryAndDispatchesItsSnapshotId() {
        val entry = PromptReferences.Entry(PromptReferences.Category.CatalogAttachment,
            "notes.md", "file:///notes.md", null, snapshotId = "snapshot")
        val action = assertIs<CompletionAction.Custom>(entry.hostedCompletion().action)
        assertEquals("attach:snapshot", action.id)
        assertEquals("", action.replacement)
    }

    @Test
    fun keepsOnlyTheLastChosenSnippetAndPreservesSurroundingText() {
        val text = "Начало [#0 · HTML-виджеты](<heartbeat-snippet:0>) середина " +
            "[#9 · Чек-лист приёмки](<heartbeat-snippet:9>) конец"
        val selectedEnd = text.indexOf(" конец")
        val updated = ChatDraft(text, selection = TextRange(selectedEnd))
            .onlyCurrentHostedSnippet("heartbeat-snippet:9")
        assertEquals("Начало середина [#9 · Чек-лист приёмки](<heartbeat-snippet:9>) конец", updated.text)
        assertEquals(updated.text.indexOf(" конец"), updated.selection.end)
    }
    @Test
    fun allReferenceCategoriesKeepTheirAddressAndExpectedCommand() {
        val categories = PromptReferences.Category.entries
        val labels = listOf("Сохранённые вложения", "Файлы сессии", "Файлы проекта", "Скилы", "Снипеты")
        val entries = categories.mapIndexed { index, category ->
            val uri =
                if (category == PromptReferences.Category.Snippet) "heartbeat-snippet:9" else "file:///path/notes.md"
            PromptReferences.Entry(category, "Note [x]", uri, "description", snapshotId =
                if (index == 0) "snapshot" else null)
        }
        assertEquals(labels, entries.map { it.hostedCompletion().category })
        entries.forEachIndexed { index, entry ->
            val action = assertIs<CompletionAction.Custom>(entry.hostedCompletion().action)
            val expected = when (entry.category) {
                PromptReferences.Category.CatalogAttachment -> "attach:snapshot"
                PromptReferences.Category.Snippet -> "snippet:heartbeat-snippet:9"
                else -> "link"
            }
            assertEquals(expected, action.id)
            if (index == 0) assertEquals("", action.replacement)
            else assertEquals("[Note \\[x\\]](<${entry.uri}>)", action.replacement)
        }
    }
}

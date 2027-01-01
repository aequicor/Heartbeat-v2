package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.LocalPromptLink
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.CompletionAction
import ru.aequicor.uikit.chat.CompletionItem
import ru.aequicor.uikit.chat.CompletionSource

@Composable
internal fun rememberHostedCompletions(
    state: Screen,
    chatId: String,
    onAction: (AiStudioAction) -> Unit,
    projectId: String? = state.chat?.projectId,
): List<CompletionSource> {
    val latest by rememberUpdatedState(state)
    val dispatch by rememberUpdatedState(onAction)
    DisposableEffect(chatId, projectId) {
        onDispose { dispatch(AiStudioAction.SearchPromptReferences(chatId, projectId, null)) }
    }
    return remember(chatId, projectId) {
        listOf(CompletionSource(setOf('@', '#', '№')) { query ->
            val snippets = query.trigger != '@'
            dispatch(AiStudioAction.SearchPromptReferences(chatId, projectId, query.term, snippets))
            val result = snapshotFlow { latest.promptReferences }.filterNotNull().first {
                it.draftId == chatId && it.projectId == projectId && it.query == query.term &&
                    it.snippetsAndSkills == snippets
            }
            result.entries.map { it.hostedCompletion() }
        })
    }
}

internal fun Screen.PromptReferences.Entry.hostedCompletion(): CompletionItem {
    val label = name.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
        .replace('\n', ' ').replace('\r', ' ')
    val target = uri.replace("<", "%3C").replace(">", "%3E").replace("\n", "%0A").replace("\r", "%0D")
    val command = when {
        snapshotId != null -> "attach:$snapshotId"
        category == Screen.PromptReferences.Category.Snippet -> "snippet:$uri"
        else -> "link"
    }
    return CompletionItem(
        id = "${category.name}:$uri:${snapshotId.orEmpty()}",
        title = name,
        category = when (category) {
            Screen.PromptReferences.Category.CatalogAttachment -> "Сохранённые вложения"
            Screen.PromptReferences.Category.SessionFile -> "Файлы сессии"
            Screen.PromptReferences.Category.ProjectFile -> "Файлы проекта"
            Screen.PromptReferences.Category.Skill -> "Скилы"
            Screen.PromptReferences.Category.Snippet -> "Снипеты"
        },
        action = CompletionAction.Custom(command, if (snapshotId != null) "" else "[$label](<$target>)"),
        detail = detail,
    )
}

/** Keep the just-inserted snippet and remove previous snippets, as the original editor does. */
internal fun ChatDraft.onlyCurrentHostedSnippet(uri: String): ChatDraft {
    val snippets = LocalPromptLink.findInComposer(text).filter { it.snippet }.toList()
    val current = snippets.lastOrNull { it.uri == uri && it.range.last < selection.end } ?: return this
    var updated = this
    var caret = selection.end
    for (link in snippets.asReversed()) {
        if (link == current) continue
        val start = link.range.first
        val after = link.range.last + 1
        val end = if (text.getOrNull(after) == ' ') after + 1 else after
        updated = updated.replace(TextRange(start, end), "")
        if (start < caret) caret -= end - start
    }
    return updated.copy(selection = TextRange(caret.coerceIn(0, updated.text.length)))
}

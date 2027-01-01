package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.DraftChat
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.CompletionAction
import ru.aequicor.uikit.chat.CompletionItem
import ru.aequicor.uikit.chat.CompletionSource
import ru.aequicor.uikit.chat.rememberHostedAgentChatState
import ru.aequicor.uikit.theme.Aurora

@Composable
internal fun HostedHypothesisChat(
    draft: Hypothesis,
    chat: DraftChat?,
    references: SkillChatReferences,
    dispatchers: SkillDispatchers,
    onChange: (Hypothesis) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRequests: () -> Unit,
    modifier: Modifier = Modifier,
    review: ExecutionResult? = null,
    projectFiles: List<String> = listOf(),
) {
    val base = rememberSkillChatServices(draft.id, dispatchers)
    val paths = remember(projectFiles, draft.files, review) {
        (draft.files.keys + review?.artifacts?.changedFiles.orEmpty() + projectFiles).distinct()
    }
    val completions = rememberHypothesisCompletions(paths)
    val services = remember(base, completions) { base.copy(completions = listOf(completions)) }
    val links = LocalUriHandler.current
    val snapshot = references.project(rememberHypothesisSnapshot(draft, chat))
    val hosted = rememberHostedAgentChatState(snapshot) { value ->
        onChange(draft.withChatDraft(value, references.edit(value)))
    }
    AuroraAgentChat(
        state = hosted, modifier = modifier, services = services,
        slots = ChatSlots(
            showDraftFileActions = true,
            expandedWork = remember(snapshot.messages) { snapshot.skillWorkKeys() },
            inputLabel = "Что ещё изменить?",
            top = { review?.let { ReviewContext(it, draft.parentVersion) } },
            empty = { SkillText("Обсудите с агентом, что изменить в гипотезе.") },
            aboveComposer = {
                val status = draftChatStatus(chat)
                if (status != null) Column(Modifier.fillMaxWidth().padding(Aurora.spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Aurora.spacing.small)) {
                    ChatStatus(status, chat?.running == true, !chat?.requests.isNullOrEmpty(), onRequests)
                }
            },
        ),
        onAction = { action ->
            when (action) {
                is ChatAction.Send -> {
                    val text = references.send(action.content, snapshot.messages)
                    onChange(draft.withChatDraft(action.content, text))
                    onSend()
                }
                is ChatAction.OpenLink -> openSkillChatLink(action.url, links)
                is ChatAction.Stop -> onStop()
                else -> Unit
            }
        },
    )
}

@Composable
internal fun rememberHypothesisSnapshot(draft: Hypothesis, chat: DraftChat?): ChatSnapshot {
    val timeline = remember(draft.id, draft.conversation, chat) {
        hypothesisTranscript(draft.id, draft.conversation, chat)
    }
    // Legacy images are Base64. Typing in the editor must not decode them again.
    val files = remember(draft.id, draft.fileAttachments, draft.attachments, draft.images) { draft.chatFiles() }
    return timeline.copy(draft = ChatDraft(draft.draft.orEmpty(), files = files))
}

@Composable
private fun rememberHypothesisCompletions(paths: List<String>): CompletionSource {
    val commands = remember {
        mapOf(
            "/причина" to "Разбери причину ошибки в инструкциях гипотезы.",
            "/сравнить" to "Сравни изменения с предыдущей версией гипотезы.",
            "/проверить" to "Проверь, нет ли в гипотезе противоречий.",
            "/исправить" to "Предложи изменения харнесса по результату проверки.",
        )
    }
    val completions = remember(paths, commands) {
        CompletionSource(setOf('@', '/')) { query ->
            if (query.trigger == '/') commands.entries.filter { it.key.drop(1).startsWith(query.term,
                ignoreCase = true) }
                .map { (command, text) -> CompletionItem(command, command, "Команды", CompletionAction.Insert(text)) }
            else paths.filter { it.contains(query.term, ignoreCase = true) }.take(4).map { path ->
                val mention = if (' ' in path) "@\"$path\"" else "@$path"
                CompletionItem(path, "@$path", "Файлы проекта", CompletionAction.Insert(mention))
            }
        }
    }
    return completions
}

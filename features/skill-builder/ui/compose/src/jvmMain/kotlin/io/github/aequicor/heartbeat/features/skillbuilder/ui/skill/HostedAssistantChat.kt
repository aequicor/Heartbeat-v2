package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatAttempt
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatMessage
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.ChatTurn
import ru.aequicor.uikit.chat.rememberHostedAgentChatState
import ru.aequicor.uikit.theme.Aurora

@Composable
internal fun HostedAssistantChat(
    state: SkillState,
    dispatchers: SkillDispatchers,
    draft: AssistantDraft,
    edit: AssistantDraft.Review,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = state.current ?: return
    val chat = state.assistant
    val services = rememberSkillChatServices(current.id, dispatchers)
    val links = LocalUriHandler.current
    var expanded by rememberSaveable(current.id) { mutableStateOf(listOf<String>()) }
    val index = remember(chat.messages) { AssistantMessageIndex(chat.messages) }
    val expandedBranches = remember(expanded) { expanded.toSet() }
    val snapshot = draft.references.project(
        rememberAssistantSnapshot(state, draft, edit.editing, expandedBranches, index),
    )
    val hosted = rememberHostedAgentChatState(snapshot, draft::updateComposer)
    AuroraAgentChat(
        state = hosted, modifier = modifier, services = services,
        slots = ChatSlots(
            showDraftFileActions = true,
            liveWorkActions = true,
            expandedWork = remember(snapshot.messages) { snapshot.skillWorkKeys() },
            autoFocus = !edit.editing && state.assistantAvailable,
            inputLabel = "Сообщение агенту",
            empty = {
                SkillText("Опишите задачу или прикрепите файлы. Агент предложит изменения для этого эксперимента.")
            },
            messageFooter = { rendered ->
                val id = index.branchIds[rendered.id]
                if (id == null) HostedAssistantFooter(rendered, index.messages[rendered.id], state, edit, onAction)
                else {
                    HostedAssistantCard {
                        RuleDisclosure("Отклонено", id in expandedBranches) {
                            expanded = if (id in expandedBranches) expanded - id else expanded + id
                        }
                    }
                }
            },
            aboveComposer = {
                state.assistantStatus()?.let { status ->
                    Column(Modifier.fillMaxWidth().padding(Aurora.spacing.small)) {
                        AssistantStatus(chat, status, onRequests)
                    }
                }
            },
        ),
        onAction = { action ->
            when (action) {
                is ChatAction.Send -> {
                    val text = draft.references.send(action.content, snapshot.messages)
                    onAction(SkillAction.Assistant.Send(current.id, text,
                        action.content.files.map { file ->
                            file.promptAttachment(draft.files.firstOrNull { it.id == file.id })
                        }))
                    draft.clear()
                }
                is ChatAction.OpenLink -> openSkillChatLink(action.url, links)
                is ChatAction.Stop -> onAction(SkillAction.Assistant.Stop)
                else -> Unit
            }
        },
    )
}

private fun AssistantDraft.updateComposer(value: ChatDraft) {
    text = references.edit(value)
    val existing = files.associateBy { it.id }
    files = value.files.filter { it.isManagedSkillFile() }.map { it.promptAttachment(existing[it.id]) }
}

@Composable
internal fun rememberAssistantSnapshot(
    state: SkillState,
    draft: AssistantDraft,
    editing: Boolean,
    expandedBranches: Set<String>,
    index: AssistantMessageIndex,
): ChatSnapshot {
    val id = "assistant-${state.current?.id.orEmpty()}"
    val chat = state.assistant
    val messages = remember(id, index, expandedBranches, chat.activity, chat.running, chat.error, chat.proposal?.id) {
        chat.hostedMessages(index.groups, expandedBranches)
    }
    val agents = remember(id, index, chat.activity) {
        (chat.messages.flatMap { it.activity } + chat.activity).children()
    }
    val files = remember(id, draft.files) { draft.files.map { it.chatFile() } }
    return ChatSnapshot(
        chatId = id,
        messages = messages,
        draft = ChatDraft(draft.text, files = files),
        subagents = agents,
        turn = if (chat.running) ChatTurn(ChatAttempt(id, 1), null, "live-assistant") else null,
        capabilities = skillChatCapabilities(chat.running, state.assistantAvailable && !editing),
    )
}

@Composable
private fun HostedAssistantFooter(
    rendered: ChatMessage,
    message: SkillState.AssistantMessage?,
    state: SkillState,
    edit: AssistantDraft.Review,
    onAction: (SkillAction) -> Unit,
) {
    val chat = state.assistant
    if (rendered.id == "proposal-${chat.proposal?.id}") {
        val proposal = chat.proposal
        if (proposal != null) {
            val reply = chat.messages.lastOrNull { !it.user && !it.rejected }
            HostedAssistantCard {
                AssistantReview(proposal, edit, state,
                    proposal.summary.isNotBlank() && proposal.summary != reply?.text, onAction)
            }
        }
    }
    if (message != null) HostedAssistantMessageDetails(message, state, edit, onAction)
}

@Composable
private fun HostedAssistantMessageDetails(
    message: SkillState.AssistantMessage,
    state: SkillState,
    edit: AssistantDraft.Review,
    onAction: (SkillAction) -> Unit,
) {
    val current = state.current ?: return
    val chat = state.assistant
    val snapshot = state.run?.takeIf { it.inputs.id == current.id }
    val sources = (message.reportIds + listOfNotNull(message.reportId))
        .filter(String::isNotBlank).distinct()
    val showOptions = !message.rejected && message.id == chat.messages.lastOrNull()?.id &&
        state.assistantAvailable && !edit.editing && chat.unsent == null && message.options.isNotEmpty()
    if (sources.isNotEmpty() || showOptions) {
        HostedAssistantCard {
            sources.forEach { id -> ReportSourceLink(id, snapshot, chat.reports[id]) }
            if (showOptions) FlowRow(horizontalArrangement = Arrangement.spacedBy(Aurora.spacing.small)) {
                message.options.forEach { option ->
                    SkillButton(option, { onAction(SkillAction.Assistant.Send(current.id, option)) })
                }
            }
        }
    }
}

@Composable
private fun HostedAssistantCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(Aurora.spacing.small)
            .background(Aurora.colors.surfaceContainer, Aurora.shapes.medium).padding(Aurora.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Aurora.spacing.small), content = content,
    )
}

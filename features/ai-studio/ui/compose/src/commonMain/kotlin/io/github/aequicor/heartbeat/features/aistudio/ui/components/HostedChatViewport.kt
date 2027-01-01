package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbDialog
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlinx.coroutines.flow.StateFlow
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatReadingAnchor
import ru.aequicor.uikit.chat.ChatSlots
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.rememberHostedAgentChatState

@Composable
internal fun HostedChatViewport(
    state: Screen,
    draftFlow: StateFlow<Screen.Draft>,
    liveFlow: StateFlow<Screen.LiveText>,
    chrome: HostedChatChrome,
    onAction: (AiStudioAction) -> Unit,
) {
    val chat = state.chat ?: return
    val draft by draftFlow.collectAsState()
    val live by liveFlow.collectAsState()
    val messages = remember(state.messages, state.live) {
        (listOfNotNull(state.live) + state.messages).distinctBy { it.id }
    }
    val session = HostedSession(state, chat, messages, draftFlow, draft, onAction)
    key(chat.id) {
        val edits = remember(session.draft.editingMessageId) { HostedDraftEdits() }
        val imports = rememberHostedImports(session)
        val editor = rememberHostedDraft(session, edits)
        val snapshot = ChatSnapshot(
            chatId = chat.id,
            messages = rememberHostedMessages(session, live),
            draft = editor.current,
            turn = session.turn(),
            subagents = rememberHostedSubagents(state),
            capabilities = session.capabilities(edits, imports),
        )
        val model = rememberHostedAgentChatState(
            snapshot,
            recordQuoteInsertion = editor.accepted != null,
            onDraftChange = { edits.publish(session, it) },
        )
        val uriHandler = LocalUriHandler.current
        val files = rememberHostedFiles(messages, state.attachments)
        val callbacks = HostedActions(session, model, edits, imports, uriHandler)
        AuroraAgentChat(
            state = model,
            onAction = callbacks::handle,
            modifier = Modifier.fillMaxSize(),
            services = rememberHostedServices(session, files, chrome.touch),
            slots = hostedSlots(session, chrome, edits, editor, imports, files),
        )
    }
}

@Composable
private fun hostedSlots(
    session: HostedSession,
    chrome: HostedChatChrome,
    edits: HostedDraftEdits,
    editor: HostedEditorSnapshot,
    imports: HostedImports,
    files: HostedFiles,
): ChatSlots {
    val screen = session.screen
    val id = session.id
    val jump = screen.referenceJump
    val navigate = remember(jump) {
        jump?.target?.let { MessageReference(it.messageId, "", target = it.hostedTarget()) }
    }
    return ChatSlots(
        showDraftFileActions = true,
        liveWorkActions = true,
        contentWidth = chrome.contentWidth,
        transcriptOverlay = chrome.overlay,
        autoFocus = chrome.focusComposer,
        onAutoFocus = chrome.onAutoFocus,
        attachmentEnabled = !session.confirming && !session.submitting,
        attachmentImporting = imports.waiting || session.importing,
        focusRequest = rememberHostedAttachmentFocus(
            id, edits.awaitingReference || session.importing || session.confirming, session.submitting, chrome.touch,
        ),
        readOnly = screen.request != null || !session.draftReady,
        expandedWork = remember(screen.expandedWork, screen.expandedSteps, screen.expandedEvents, session.messages) {
            screen.hostedWorkKeys(session.messages)
        },
        initialAnchor = screen.restoreAnchor.messageId?.let { ChatReadingAnchor(it, screen.restoreAnchor.offset) },
        top = { HostedHeader(chrome, screen) },
        aboveComposer = { HostedChatStatus(screen, session.draft, chrome.touch, edits.failed, session.dispatch) },
        onOpenSource = { session.open(it) },
        onWorkExpanded = { message, expanded, step, event ->
            session.dispatch(hostedWorkAction(message, expanded, step, event))
        },
        onAllWorkExpanded = { message, expanded ->
            session.dispatch(AiStudioAction.SetWorkExpanded(message, expanded))
        },
        onLoadEarlier = screen.olderMessagesBefore?.let { before ->
            { session.dispatch(AiStudioAction.LoadOlderMessages(id, before)) }
        },
        onReadingPosition = { message, offset ->
            session.dispatch(AiStudioAction.ReadAt(id, Screen.Anchor(message, offset)))
        },
        navigateTo = navigate,
        navigationSequence = jump?.sequence ?: 0L,
        onReply = { edits.reply(session, it) },
        onQuote = { sources, draft -> edits.quote(session, editor.source, sources, draft) },
        onEdit = { session.dispatch(AiStudioAction.EditMessage(it.id)) },
        onFilesAdded = { imports.add(session, it) },
        onFileEdited = { old, updated, changed -> imports.update(session, old, updated, changed) },
        onFileRemoved = { session.dispatch(AiStudioAction.Detach(it)) },
        tryOpenFile = { owner, file ->
            session.dispatch(files.open(owner, file))
            true
        },
    )
}

@Composable
private fun HostedChatStatus(
    state: Screen, draft: Screen.Draft, touch: Boolean, draftSyncFailure: Boolean, onAction: (AiStudioAction) -> Unit,
) {
    if (state.pendingEditMessageId != null) {
        HbDialog(
            title = "Отменить текущие изменения?",
            onDismissRequest = { onAction(AiStudioAction.DismissEditSwitch) },
            actions = {
                HbButton("Остаться", { onAction(AiStudioAction.DismissEditSwitch) }, variant = HbButtonVariant.Ghost)
                HbButton("Отменить изменения", { onAction(AiStudioAction.ConfirmEditSwitch) })
            },
        ) { AuroraText("Несохранённые изменения текущего сообщения будут удалены.") }
    }
    Column {
        if (draftSyncFailure) AuroraHeaderStorageError("Не удалось сохранить ссылку в черновике. Повторите действие.")
        state.conflictedEditText?.let { text ->
            val clipboard = LocalClipboardManager.current
            AuroraHeaderStorageError("Исходное сообщение изменилось или недоступно. Черновик редактирования сохранён.")
            Row {
                HbButton("Скопировать текст", { clipboard.setText(AnnotatedString(text)) },
                    variant = HbButtonVariant.Ghost)
                HbButton("Отменить редактирование", { onAction(AiStudioAction.DiscardConflictedEdit) },
                    variant = HbButtonVariant.Ghost)
            }
        }
        if (state.referenceUnavailable) {
            AuroraHeaderStorageError(if (
                draft.replacesFailedMessage) "Исходное сообщение недоступно" else "Исходная версия недоступна")
        }
        if (!state.allowsFileImport && state.fileChoices.isNotEmpty()) {
            AuroraAttachMenu(state.fileChoices, state.attachments, touch, onAction)
        }
        if (state.attachmentErrorFor == state.chat?.id) {
            AuroraHeaderStorageError(state.attachmentErrorMessage ?: "Не удалось добавить вложение")
        }
        state.request?.let { AuroraRequestPanel(it, touch, onAction) }
    }
}

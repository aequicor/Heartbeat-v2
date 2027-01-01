package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.AuroraAgentChat
import ru.aequicor.uikit.chat.ChatCapabilities
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.rememberHostedAgentChatState

/** The host keeps ownership until session creation succeeds. */
@Composable
internal fun HostedBootstrapViewport(
    state: Screen,
    bootstrap: Screen.SessionBootstrapState,
    chat: Screen.Chat,
    touch: Boolean,
    contentWidth: Dp,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
) {
    val id = bootstrap.id
    val source = rememberHostedFileSource()
    val dispatchers = hostedAttachmentDispatchers()
    val scope = rememberCoroutineScope()
    val screenFlow = hostedAttachmentScreen()
    val input = rememberUpdatedState(HostedBootstrapInput(state, bootstrap, chat))
    val currentAction = rememberUpdatedState(onAction)
    val controller = remember(id, bootstrap.project, source, dispatchers, scope, screenFlow) {
        HostedBootstrapActions(
            input, currentAction, source, dispatchers, scope, screenFlow,
        )
    }
    val flow = id in state.importingAttachmentsFor || !state.pendingAttachments[id].isNullOrEmpty()
    DisposableEffect(controller) { onDispose { controller.dispose() } }
    SideEffect(bootstrap.operation, bootstrap.error) { controller.acknowledgeSubmit() }
    SideEffect(
        controller.pendingFiles, flow, bootstrap.attachments, state.attachmentErrorFor, state.attachmentErrorMessage,
        controller.importTerminal,
    ) {
        controller.acknowledgeFiles(flow)
    }
    val submitting = bootstrap.operation == Screen.SessionBootstrapState.Operation.CreatingSession
    val blocked = bootstrapSendingBlocked(state, bootstrap, controller.pendingSubmit, controller.pendingFiles)
    val snapshot = hostedBootstrapSnapshot(state, bootstrap, submitting, controller.pendingSubmit, blocked)
    val model = rememberHostedAgentChatState(snapshot) { next ->
        if (next.text != bootstrap.text && !submitting) onAction(AiStudioAction.EditDraft(id, next.text))
    }
    val services = hostedBootstrapServices(state, bootstrap, onAction)
    val slots = hostedBootstrapSlots(state, bootstrap, touch, contentWidth, flow, controller, header)
    val uriHandler = LocalUriHandler.current
    AuroraAgentChat(model, onAction = { controller.handle(it, model, blocked, uriHandler) },
        modifier = modifier, services = services, slots = slots)
}

@Composable
private fun hostedBootstrapSnapshot(
    state: Screen,
    bootstrap: Screen.SessionBootstrapState,
    submitting: Boolean,
    pendingSubmit: Boolean,
    blocked: Boolean,
): ChatSnapshot {
    val files = remember(bootstrap.attachments) { bootstrap.attachments.map { it.hostedFile() } }
    return ChatSnapshot(
        chatId = bootstrap.id.ifBlank { "bootstrap-pending" },
        draft = ChatDraft(text = bootstrap.text, files = files),
        capabilities = ChatCapabilities(
            attachments = state.allowsFileImport || bootstrap.attachments.isNotEmpty(),
            allowDeferredReading = true, quotes = false, reply = false, edit = false, stop = false,
            inputEnabled = !submitting && !pendingSubmit, sendEnabled = !blocked,
        ),
    )
}

internal fun bootstrapSendingBlocked(
    state: Screen,
    bootstrap: Screen.SessionBootstrapState,
    pendingSubmit: Boolean,
    pendingFiles: Boolean,
): Boolean {
    val id = bootstrap.id
    val pending = pendingSubmit || pendingFiles || id in state.importingAttachmentsFor
    val busy = id in state.pendingAttachments || bootstrap.operation != null || state.isChangingAgentSetting(id)
    val picker = bootstrap.picker
    val choosing = picker.confirmed == null || picker.step != null || picker.securityModeBusy
    val security = picker.securityModeError != null || picker.securityMode?.requiresUserChoice == true
    val invalidFile = bootstrap.attachments.any { it.hasInvalidImageExtension() }
    val invalid = choosing || security || invalidFile
    return pending || busy || invalid
}

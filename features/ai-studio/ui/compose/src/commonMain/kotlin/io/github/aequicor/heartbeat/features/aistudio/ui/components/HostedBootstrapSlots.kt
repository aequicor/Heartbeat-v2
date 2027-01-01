package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_attachment_error
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.session_creation_failed
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.session_project_unavailable
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.chat.ChatSlots

@Composable
internal fun hostedBootstrapSlots(
    state: Screen,
    bootstrap: Screen.SessionBootstrapState,
    touch: Boolean,
    contentWidth: Dp,
    flow: Boolean,
    controller: HostedBootstrapActions,
    header: @Composable () -> Unit,
): ChatSlots {
    val id = bootstrap.id
    val submitting = bootstrap.operation == Screen.SessionBootstrapState.Operation.CreatingSession
    val attachmentFocus = rememberHostedAttachmentFocus(id, flow, submitting, touch)
    val retryReady = !touch && bootstrap.error != null && !submitting
    val retryFocus = if (retryReady && !controller.pendingSubmit) controller.attempts else 0L
    val pickAvailable = state.allowsFileImport && bootstrap.operation == null && !controller.pendingSubmit
    val pickUnblocked = id !in state.pendingAttachments && !flow && !controller.pendingFiles
    return ChatSlots(
        showDraftFileActions = true,
        contentWidth = contentWidth,
        focusRequest = attachmentFocus + retryFocus,
        retainDraftOnSend = true,
        attachmentEnabled = pickAvailable && pickUnblocked,
        attachmentImporting = controller.pendingFiles || id in state.importingAttachmentsFor,
        top = header,
        empty = {},
        aboveComposer = { HostedBootstrapStatus(state, bootstrap) },
        onFilesAdded = controller::addFiles,
        onFileEdited = controller::editFile,
        onFileRemoved = { controller.removeFile(it) },
    )
}

@Composable
private fun HostedBootstrapStatus(state: Screen, bootstrap: Screen.SessionBootstrapState) {
    when (bootstrap.error) {
        Screen.SessionBootstrapState.Error.ProjectUnavailable ->
            AuroraHeaderStorageError(stringResource(Res.string.session_project_unavailable))
        Screen.SessionBootstrapState.Error.StorageFailure -> if (bootstrap.pendingProject == null) {
            AuroraHeaderStorageError(stringResource(Res.string.session_creation_failed))
        }
        else -> Unit
    }
    if (state.attachmentErrorFor == bootstrap.id) {
        AuroraHeaderStorageError(state.attachmentErrorMessage ?: stringResource(Res.string.chat_attachment_error))
    }
}

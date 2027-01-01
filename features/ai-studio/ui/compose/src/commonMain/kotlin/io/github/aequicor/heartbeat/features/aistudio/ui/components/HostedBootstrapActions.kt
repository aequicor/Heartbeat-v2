package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.UriHandler
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ru.aequicor.uikit.chat.AgentChatState
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.CompletionAction

internal class HostedBootstrapActions(
    private val input: State<HostedBootstrapInput>,
    private val dispatch: State<(AiStudioAction) -> Unit>,
    private val source: (List<ChatFile>) -> AttachmentImportSource,
    private val dispatchers: HostedAttachmentDispatchers?,
    private val scope: CoroutineScope,
    screen: StateFlow<Screen>? = null,
) {
    var pendingSubmit by mutableStateOf(false)
    var pendingFiles by mutableStateOf(false)
    var attempts by mutableLongStateOf(0L)
    private var filesBeforeChange: List<Screen.File>? = null
    private var errorBeforeChange: Pair<String?, String?> = null to null
    private val observation = HostedImportObservation(scope, screen)
    val importTerminal get() = observation.terminal
    private var awaitingImport = false
    private val draftId get() = input.value.bootstrap.id

    fun acknowledgeSubmit() {
        if (input.value.bootstrap.operation != null || input.value.bootstrap.error != null) pendingSubmit = false
    }

    fun acknowledgeFiles(active: Boolean) {
        if (!awaitingImport) return
        val current = input.value.state
        val error = current.attachmentErrorFor to current.attachmentErrorMessage
        val newError = current.attachmentErrorFor == draftId && error != errorBeforeChange
        val acknowledged = active || input.value.bootstrap.attachments != filesBeforeChange || newError ||
            observation.isTerminal(current)
        if (pendingFiles && acknowledged) {
            pendingFiles = false
            awaitingImport = false
            observation.observed()
        }
    }

    fun addFiles(files: List<ChatFile>) {
        if (pendingFiles) return
        val draft = input.value.bootstrap
        val existing = draft.attachments.associateBy { it.id }
        val added = files.filter { it.id !in existing }
        if (added.isEmpty()) return
        filesBeforeChange = draft.attachments
        errorBeforeChange = input.value.state.attachmentErrorFor to input.value.state.attachmentErrorMessage
        pendingFiles = true
        val origin = if (added.any { it.bytes != null }) AiStudioAction.ImportAttachments.Origin.ClipboardImage
        else AiStudioAction.ImportAttachments.Origin.File
        awaitingImport = true
        dispatch.value(AiStudioAction.ImportAttachments(draftId, observation.guard(source(added), draftId), origin))
    }

    fun dispose() {
        awaitingImport = false
        observation.observed()
    }

    fun removeFile(id: String) { dispatch.value(AiStudioAction.Detach(id)) }

    fun editFile(original: ChatFile, updated: ChatFile, imageChanged: Boolean) {
        val previous = input.value.bootstrap.attachments.firstOrNull { it.id == original.id }
            ?.takeUnless { pendingFiles } ?: return
        val changed = updated.name != previous.name || updated.description != previous.description.orEmpty() ||
            updated.deferred != previous.deferredReading
        if (!imageChanged && !changed) return
        pendingFiles = true
        scope.launch {
            try {
                val thumbnail = if (imageChanged) hostedEditedThumbnail(updated.preview, dispatchers?.default) else null
                dispatch.value(AiStudioAction.UpdateDraftAttachment(
                    draftId, original.id, updated.name, updated.description, updated.deferred,
                    if (imageChanged) source(listOf(updated)) else null, thumbnail,
                ))
            } finally {
                pendingFiles = false
            }
        }
    }

    fun handle(action: ChatAction, model: AgentChatState, blocked: Boolean, uriHandler: UriHandler) {
        when (action) {
            is ChatAction.Send -> {
                if (!blocked && !pendingFiles && !pendingSubmit) submit(action)
                else restoreControls(model)
            }
            is ChatAction.Completion -> complete(action, model)
            is ChatAction.OpenLink -> uriHandler.openUri(action.url)
            else -> Unit
        }
    }

    private fun restoreControls(model: AgentChatState) {
        val current = input.value
        val creating = current.bootstrap.operation == Screen.SessionBootstrapState.Operation.CreatingSession
        val blocked = bootstrapSendingBlocked(current.state, current.bootstrap, pendingSubmit, pendingFiles)
        model.capabilities(model.snapshot.capabilities.copy(
            inputEnabled = !creating && !pendingSubmit,
            sendEnabled = !blocked,
        ))
    }

    private fun submit(action: ChatAction.Send) {
        attempts++
        pendingSubmit = true
        val settings = input.value.chat
        dispatch.value(AiStudioAction.SubmitSessionBootstrap(
            input.value.bootstrap.project, action.content.text, settings.scenario, settings.access, settings.effort,
        ))
    }

    private fun complete(action: ChatAction.Completion, model: AgentChatState) {
        val command = (action.item.action as? CompletionAction.Custom)?.id.orEmpty()
        when {
            command.startsWith("attach:") -> {
                val id = command.removePrefix("attach:")
                val current = input.value
                val idle = !pendingFiles && !pendingSubmit && current.bootstrap.operation == null
                val noImport = draftId !in current.state.importingAttachmentsFor &&
                    draftId !in current.state.pendingAttachments
                val available = idle && noImport
                if (available && current.bootstrap.attachments.none { it.id == id }) {
                    dispatch.value(AiStudioAction.AttachCatalogFile(draftId, id))
                }
            }
            command.startsWith("snippet:") -> {
                val current = model.draft
                val next = current.onlyCurrentHostedSnippet(command.removePrefix("snippet:"))
                if (next != current) model.editDraft(next)
            }
        }
    }
}

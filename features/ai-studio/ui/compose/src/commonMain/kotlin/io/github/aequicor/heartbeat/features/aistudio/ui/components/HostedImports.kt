package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ru.aequicor.uikit.chat.ChatFile

/** Attachment operations are confirmed by the store. An edit never deletes the original first. */
internal class HostedImports(
    private val scope: CoroutineScope,
    private val source: (List<ChatFile>) -> AttachmentImportSource,
    private val dispatchers: HostedAttachmentDispatchers?,
    screen: StateFlow<Screen>? = null,
) {
    private var before by mutableStateOf<List<Screen.File>?>(null)
    private var errorBefore: Pair<String?, String?> = null to null
    private val observation = HostedImportObservation(scope, screen)
    val terminal get() = observation.terminal
    private var awaitingImport = false
    val waiting: Boolean get() = before != null

    fun acknowledge(session: HostedSession) {
        if (!awaitingImport) return
        val state = session.screen
        val imported = session.importing || session.confirming
        val error = state.attachmentErrorFor to state.attachmentErrorMessage
        val newError = state.attachmentErrorFor == session.id && error != errorBefore
        val settled = newError || state.attachments != before || observation.isTerminal(state)
        if (waiting && (imported || settled)) {
            before = null
            awaitingImport = false
            observation.observed()
        }
    }

    fun add(session: HostedSession, files: List<ChatFile>) {
        val saved = session.screen.attachments
        val ids = saved.mapTo(mutableSetOf(), Screen.File::id)
        val added = files.filter { ids.add(it.id) }
        if (added.isNotEmpty() && !waiting) {
            before = saved
            errorBefore = session.screen.attachmentErrorFor to session.screen.attachmentErrorMessage
            val origin = if (added.any { it.bytes != null }) {
                AiStudioAction.ImportAttachments.Origin.ClipboardImage
            } else AiStudioAction.ImportAttachments.Origin.File
            awaitingImport = true
            val guarded = observation.guard(source(added), session.id)
            session.dispatch(AiStudioAction.ImportAttachments(session.id, guarded, origin))
        }
    }

    fun fromCatalog(session: HostedSession, id: String) {
        val canAttach = !waiting && !session.importing && !session.confirming
        if (canAttach && session.screen.attachments.none { it.id == id }) {
            // Catalog selection and a subsequent Send are serialized by the Store queue.
            // It can return without changing state, so it must not start an unacknowledgeable wait.
            session.dispatch(AiStudioAction.AttachCatalogFile(session.id, id))
        }
    }

    fun dispose() {
        observation.observed()
        awaitingImport = false
        before = null
    }

    fun update(session: HostedSession, original: ChatFile, updated: ChatFile, imageChanged: Boolean) {
        val detailsChanged = updated.name != original.name || updated.description != original.description
        val changed = detailsChanged || imageChanged || updated.deferred != original.deferred
        if (!changed || !original.canEdit || waiting) return
        before = session.screen.attachments
        scope.launch {
            try {
                val preview = if (imageChanged) hostedEditedThumbnail(updated.preview, dispatchers?.default) else null
                session.dispatch(
                    AiStudioAction.UpdateDraftAttachment(
                        session.id, original.id, updated.name, updated.description, updated.deferred,
                        if (imageChanged) source(listOf(updated)) else null, preview,
                    ),
                )
            } finally {
                before = null
            }
        }
    }
}

@Composable
internal fun rememberHostedImports(session: HostedSession): HostedImports {
    val scope = rememberCoroutineScope()
    val fileSource = rememberHostedFileSource()
    val latest by rememberUpdatedState(fileSource)
    val dispatchers = hostedAttachmentDispatchers()
    val screen = hostedAttachmentScreen()
    val files = remember(session.id, scope, dispatchers, screen) {
        HostedImports(scope, { latest(it) }, dispatchers, screen)
    }
    val terminal = files.terminal
    SideEffect(session.screen, terminal) { files.acknowledge(session) }
    DisposableEffect(files) { onDispose { files.dispose() } }
    return files
}

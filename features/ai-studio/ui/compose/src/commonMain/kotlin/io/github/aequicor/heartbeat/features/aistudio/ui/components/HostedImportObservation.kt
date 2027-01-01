package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Tracks an individual import without relying on UI frames in a hosted screen. */
internal class HostedImportObservation(
    private val scope: CoroutineScope? = null,
    private val screen: StateFlow<Screen>? = null,
) {
    private var current: CompletableDeferred<Unit>? = null
    var terminal by mutableStateOf<Screen?>(null)
        private set

    fun guard(source: AttachmentImportSource, draftId: String? = null): AttachmentImportSource {
        val observed = CompletableDeferred<Unit>()
        current = observed
        terminal = null
        return AttachmentImportSource { consume ->
            try {
                source.withReferences(consume)
            } finally {
                if (screen == null || scope == null || draftId == null) observed.await()
                else observeTerminal(observed, draftId)
            }
        }
    }

    private fun observeTerminal(attempt: CompletableDeferred<Unit>, id: String) {
        val flow = checkNotNull(screen)
        checkNotNull(scope).launch {
            val result = flow.first { id !in it.importingAttachmentsFor }
            if (current === attempt) terminal = result
        }
    }

    fun isTerminal(state: Screen): Boolean = terminal?.let { it == state } == true

    fun observed() {
        current?.complete(Unit)
        current = null
        terminal = null
    }
}

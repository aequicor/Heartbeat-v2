package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import kotlinx.coroutines.flow.StateFlow
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface MarkdownViewerStore {

    val state: StateFlow<MarkdownViewerState?>

    @Throwable(CancellationException::class)
    suspend fun dispatch(action: MarkdownViewerAction)
}

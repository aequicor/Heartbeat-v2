package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus

internal val LocalAuroraWorkResultSelections = staticCompositionLocalOf<AuroraWorkResultSelections?> { null }

internal class AuroraWorkResultSelections {

    private val results = mutableStateListOf<SelectionState>()
    private var lastWorkingReply: Reply? = null

    fun register(selection: SelectionState) {
        results.add(selection)
    }

    fun remove(selection: SelectionState) {
        results.remove(selection)
    }

    @Composable
    fun keepSelectedRevision(incoming: Reply): Reply {
        // Keep the selected work result mounted so its native selection and bounds survive completion.
        val visible = lastWorkingReply?.takeIf {
            incoming.status == ReplyStatus.Completed && results.any { it.selectedTexts.isNotEmpty() }
        } ?: incoming
        SideEffect { lastWorkingReply = visible.takeIf { it.status == ReplyStatus.Working } }
        return visible
    }
}

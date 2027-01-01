package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind

internal val WorkEvent.shellName: String?
    get() = title?.takeIf { it.lowercase() in ShellToolTitles }

private val ShellToolTitles = setOf("bash", "powershell", "pwsh")

internal val WorkEvent.isCommand: Boolean
    get() = operation == ToolOperation.EXECUTE || (operation == null || operation == ToolOperation.OTHER) && shellName != null

internal fun WorkEvent.glyph() = if (isCommand) HbIconGlyph.Terminal else when (kind) {
    WorkEventKind.File -> HbIconGlyph.Document
    WorkEventKind.Search, WorkEventKind.Check -> HbIconGlyph.Search
    WorkEventKind.Thinking -> HbIconGlyph.Thinking
}

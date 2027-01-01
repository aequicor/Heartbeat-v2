package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction

internal class HostedHeaderOptions(
    val showNavigation: Boolean,
    val edgeInset: Dp,
    val captionClearance: Dp,
    val caption: HbWindowCaption,
    val onHeaderAction: (AiStudioAction) -> Unit,
    val onDesktopTitleReady: (FocusRequester) -> Unit,
)

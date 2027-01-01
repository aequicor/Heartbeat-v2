package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen

internal class HostedBootstrapInput(
    val state: Screen,
    val bootstrap: Screen.SessionBootstrapState,
    val chat: Screen.Chat,
)

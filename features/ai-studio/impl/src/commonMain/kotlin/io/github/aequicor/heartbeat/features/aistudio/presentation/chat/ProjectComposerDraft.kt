package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import kotlinx.serialization.Serializable

@Serializable
internal data class ProjectComposerDraft(
    val text: String = "",
    val attachments: List<AiStudioScreenState.File> = emptyList(),
    val catalogSnapshotIds: Map<String, String> = emptyMap(),
)
